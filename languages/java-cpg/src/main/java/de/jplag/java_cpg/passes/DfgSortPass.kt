package de.jplag.java_cpg.passes

import de.fraunhofer.aisec.cpg.TranslationContext
import de.fraunhofer.aisec.cpg.TranslationResult
import de.fraunhofer.aisec.cpg.graph.*
import de.fraunhofer.aisec.cpg.graph.declarations.*
import de.fraunhofer.aisec.cpg.graph.declarations.Function
import de.fraunhofer.aisec.cpg.graph.edges.flows.Dataflow
import de.fraunhofer.aisec.cpg.graph.edges.flows.EvaluationOrder
import de.fraunhofer.aisec.cpg.graph.expressions.*
import de.fraunhofer.aisec.cpg.graph.types.IncompleteType
import de.fraunhofer.aisec.cpg.helpers.SubgraphWalker
import de.fraunhofer.aisec.cpg.helpers.identitySetOf
import de.fraunhofer.aisec.cpg.helpers.toIdentitySet
import de.fraunhofer.aisec.cpg.passes.EvaluationOrderGraphPass
import de.fraunhofer.aisec.cpg.passes.TranslationResultPass
import de.fraunhofer.aisec.cpg.passes.configuration.DependsOn
import de.fraunhofer.aisec.cpg.processing.strategy.Strategy
import de.jplag.java_cpg.CpgNormalization.DFG_NORMALIZATION
import de.jplag.java_cpg.token.CpgTokenType
import de.jplag.java_cpg.token.CpgTokenizer
import de.jplag.java_cpg.transformation.TransformationException
import de.jplag.java_cpg.transformation.matching.edges.CpgNthEdge
import de.jplag.java_cpg.transformation.matching.edges.Edges.BLOCK__STATEMENTS
import de.jplag.java_cpg.transformation.matching.pattern.PatternUtil.desc
import de.jplag.java_cpg.transformation.operations.GraphMutationContext
import de.jplag.java_cpg.transformation.operations.RemoveOperation
import de.jplag.java_cpg.transformation.operations.TransformationUtil
import de.jplag.java_cpg.visitor.NodeOrderStrategy
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import java.util.*


/**
 * This pass sorts independent statements, removes statement that can be (conservatively) determined as useless, and builds
 * the DFG. The original DFG of the CPG library is reset.
 */
@DependsOn(EvaluationOrderGraphPass::class)
class DfgSortPass(ctx: TranslationContext) : TranslationResultPass(ctx) {

    override fun accept(result: TranslationResult) {
        val mutationContext = requireNotNull(passConfig<GraphMutationPassConfiguration>()) {
            "DfgSortPass requires translation-owned graph mutation state"
        }.mutationContext
        val recorder = mutationContext.recorder

        for (unit in result.components.flatMap { it.translationUnits }) {
            // Keep dependency analysis and its assignment cache local to each translation unit.
            DfgUnitSorter(mutationContext).sort(unit)
        }
        recorder.record(DFG_NORMALIZATION) { ctx.tokenize(result) }
    }

    override fun cleanup() {}
}

private class DfgUnitSorter(private val mutationContext: GraphMutationContext) {
    private var state: State = State()
    // Distinct nodes can be equal (e.g. two blocks with the same source location after a loop conversion), so the
    // sorter's node collections compare nodes by identity. The variable state (State) is the exception.
    private var stateSafe: MutableMap<Node, State?> = IdentityHashMap()
    private val assignments = IdentityHashMap<Expression, IdentityHashMap<ValueDeclaration, Assignment>>()
    private val logger: Logger = LoggerFactory.getLogger(DfgSortPass::class.java)

    fun sort(tu: TranslationUnit) {
        val functions = tu.functions.filter { it.body != null && it.name.localName.isNotEmpty() }
        functions.forEach { calculateVariableDependencies(it) }
    }

    private fun calculateVariableDependencies(root: Function) {
        logger.debug("Analyze %s".format(desc(root)))

        val childNodes = SubgraphWalker.flattenAST(root.body)
        childNodes.forEach {
            it.prevDFGEdges.clear()
            it.nextDFGEdges.clear()
        }

        val analysisEndpoints = getAnalysisEndpoints(childNodes)
        state = State()
        stateSafe = IdentityHashMap()

        /*
         * handle() sets DFG edges between assignments and references of the same variable
         * These DFG edges are then used in analyzeDfg()
         */
        worklist(
            analysisEndpoints,
            { val change = handle(it); change },
            { it.prevEOG.sortedBy { it.location?.region }.reversed() },
            succFilter = { _, change -> change }
        )

        // Removing statements changes structural hashes, but not node ownership.
        val parentInfo = IdentityHashMap<Node, ParentInfo>()
        val movableStatements = getMovableStatements(root, null, parentInfo)

        val finalState = stateSafe[root]
            ?: throw TransformationException("EOG traversion did not reach the start - cannot sort statements")

        /*
         * Sets DFG edges between statements
         */
        analyzeDfg(finalState, movableStatements, parentInfo)

        /*
         * Determines statements that must be kept, and in order relative to one another.
         */
        val essentialNodesOut = mutableListOf<Expression>()
        extractEssentialNodes(root.body as Expression, essentialNodesOut)
        essentialNodesOut.sortBy { it.location?.region }
        val essentialNodeSet = essentialNodesOut.toIdentitySet()

        /*
         * Determines statements on which essential statements are DFG-dependent.
         */
        val movableStatementSet = movableStatements.toIdentitySet()
        val relevantStatements = extractRelevantStatements(essentialNodesOut, parentInfo)
            .filter { it in movableStatementSet }
        val relevantStatementSet = relevantStatements.toIdentitySet()

        removeIrrelevantStatements(relevantStatementSet, movableStatements, parentInfo)


        /*
         *  Sets DFG edges between statements that contain dfg-related statements in inner blocks
         *  e.g. DeclarationStatement --> WhileStatement using the declared variable
         */
        // A tracked edge is marked for the loop. Its value records whether it also represents an ordinary dependency.
        val loopEdges = IdentityHashMap<Dataflow, Boolean>()
        extractTransitiveDependencies(relevantStatements, relevantStatementSet, parentInfo, loopEdges)

        // loop dependencies are only needed to determine relevant statements, but disturb the reordering
        relevantStatements.forEach {
            it.prevDFGEdges.removeIf { edge ->
                edge.start !in relevantStatementSet || loopEdges[edge] == false
            }
            it.nextDFGEdges.removeIf { edge ->
                edge.end !in relevantStatementSet || loopEdges[edge] == false
            }
        }

        reorderStatements(essentialNodeSet, relevantStatements, parentInfo, root.body as Block)

    }

    private fun getAnalysisEndpoints(nodes: List<Node>): List<Node> {
        val endpoints = nodes.filter { it is Return || it is Throw }

        // CPG 8.3.0 leaves assertion messages on separate EOG paths, unreachable backwards from returns.
        // Start at their exits so conditional message operands are visited as well.
        val assertionMessageExits = nodes.filterIsInstance<Assert>().mapNotNull { it.message }
            .flatMap { TransformationUtil.getEogBorders(it).exits }
        return endpoints + assertionMessageExits
    }

    private fun extractTransitiveDependencies(
        relevantStatements: List<Node>,
        relevantStatementSet: Set<Node>,
        parentInfo: MutableMap<Node, ParentInfo>,
        loopEdges: IdentityHashMap<Dataflow, Boolean>,
    ) {
        val depth = { node: Node -> parentInfo[node]?.depth ?: 0 }
        val parent = { node: Node -> parentInfo[node]?.parent ?: node }

        val dfgEdges = relevantStatements.filterIsInstance<Expression>()
            .flatMap { statement -> statement.prevDFGEdges }
            .filter { edge -> edge.start in relevantStatementSet && edge.end in relevantStatementSet }

        dfgEdges.forEach { edge ->
            val dfgPredecessor = edge.start
            val statement = edge.end

            val (predBlock, stmtBlock) = getSiblingAncestors(dfgPredecessor, statement, depth, parent)

            // no self-dependencies
            if (predBlock === stmtBlock) return@forEach

            if (stmtBlock is Return || statementBefore(predBlock, stmtBlock, parent)) {
                if (predBlock.nextDFGEdges.any { it.end === stmtBlock }) return@forEach
                // write-read dependency
                predBlock.nextDFGEdges.add(stmtBlock)
            } else {
                if (predBlock.nextDFGEdges.none { it.end === stmtBlock }) {
                    // this edge shows that the value reaches the next iteration
                    predBlock.nextDFGEdges.add(stmtBlock)
                }
                // Mark the lifted edges, including duplicates, so they cannot leave a cycle in the schedule.
                predBlock.nextDFGEdges.filter { it.end === stmtBlock }
                    .forEach { loopEdges[it] = false }

                // CPG coalesces equal edges. Keep this ordinary dependency even if a loop edge already occupies its slot.
                val ordinary = Dataflow(stmtBlock, predBlock)
                if (!stmtBlock.nextDFGEdges.add(ordinary)) {
                    val retained = stmtBlock.nextDFGEdges.first { it == ordinary }
                    if (loopEdges.containsKey(retained)) {
                        loopEdges[retained] = true
                    }
                }
            }
        }
    }

    private fun analyzeDfg(
        variableData: MutableMap<Declaration, VariableData>,
        movableStatements: List<Expression>,
        parentInfo: MutableMap<Node, ParentInfo>,
    ) {

        val depth = { node: Node -> parentInfo[node]?.depth ?: 0 }

        // Loop bodies can appear more than once in the movable statements list.
        val subtreeNodes = IdentityHashMap<Node, List<Node>>()
        movableStatements.forEach { statement ->
            subtreeNodes.computeIfAbsent(statement) { SubgraphWalker.flattenAST(statement) }
        }

        val allReferences = variableData.values.flatMap { it.assignments + it.references }

        val referenceParentStatement =
            allReferences.associateWithTo(IdentityHashMap<Node, Expression?>()) { reference ->
                // Keep the deepest movable owner of this exact reference or assignment.
                movableStatements.filter { subtreeNodes[it]?.any { child -> child === reference } == true }
                    .maxByOrNull { depth(it) }
            }

        for (statement: Expression in movableStatements) {

            val childReferences = getImmediateChildReferences(statement, subtreeNodes)

            // map to assignments/declarations/... where current value might be set
            val seenDependencies = identitySetOf<Node>()
            val valueDependencies = childReferences.flatMap { it.prevDFG }
                //only references to values, not methods
                .filter { it !is Method && seenDependencies.add(it) }
                //only local variables, not class members etc.
                .filter { assignment -> isLocal(assignment, statement) }

            // map to movable statements that contain these value definitions
            val dependentStatements = valueDependencies.flatMap { dfgPredecessor ->
                when (dfgPredecessor) {
                    is Parameter -> listOf(dfgPredecessor)
                    is Assign -> {
                        // Inner assignments cannot move independently of an opaque statement.
                        val owner = referenceParentStatement[dfgPredecessor]
                        listOf(if (owner is Switch || owner is Synchronized) owner else dfgPredecessor)
                    }

                    is Field -> listOf()
                    else -> listOfNotNull(referenceParentStatement[dfgPredecessor])
                    // but no self-dependencies

                }
            }.filterNot { it === statement }

            dependentStatements
                .forEach { dfgPredecessor ->
                    dfgPredecessor.nextDFGEdges.add(statement)
                }
        }

    }

    private fun getImmediateChildReferences(
        statement: Expression,
        subtreeNodes: Map<Node, List<Node>>,
    ): List<Node> {
        val statements: List<Node?> = when (statement) {
            is While -> listOf(statement.condition)
            is DoWhile -> listOf(statement.condition)
            is IfElse -> listOf(statement.condition)
            is For -> listOf(
                statement.initializerStatement,
                statement.condition,
                statement.iterationStatement
            )

            is ForEach -> listOf(statement.iterable, statement.variable)

            is Try -> statement.resources
            else -> listOf(statement)
        }

        return statements.filterNotNull().flatMap { subtreeNodes[it] ?: listOf() }
            .filter { it is Reference || it is Assign }
    }

    private fun getSiblingAncestors(
        dfgPredecessor: Node,
        statement: Node,
        depth: (Node) -> Int,
        parent: (Node) -> Node,
    ): Pair<Node, Node> {
        var predBlock: Node = dfgPredecessor
        var stmtBlock: Node = statement
        if (!sameBlock(predBlock, stmtBlock)) {
            //find common ancestor, create transitive dependency
            while (true) {
                val diff = depth(predBlock) - depth(stmtBlock)

                if (diff >= 1) {
                    predBlock = parent(predBlock)
                } else if (diff <= -1) {
                    stmtBlock = parent(stmtBlock)
                } else if (parent(predBlock) !== parent(stmtBlock)) {
                    predBlock = parent(predBlock)
                    stmtBlock = parent(stmtBlock)
                } else {
                    break
                }

            }
        }
        return Pair(predBlock, stmtBlock)
    }

    private fun statementBefore(a: Node, b: Node, parent: (Node) -> Node): Boolean {
        val block = parent(a)
        if (block is Block && block === parent(b)) {
            // Transformed siblings may have overlapping source regions that no longer reflect execution order.
            return block.statements.indexOfFirst { it === a } < block.statements.indexOfFirst { it === b }
        }
        if (a.location == null || b.location == null) {
            return eogBefore(a, b)
        }
        return a.location!!.region <= b.location!!.region
    }

    private fun eogBefore(a: Node, b: Node): Boolean {
        val walker = SubgraphWalker.IterativeGraphWalker(Strategy::EOG_FORWARD)
        var found = false
        walker.registerOnNodeVisit { node, _ -> if (node === b) found = true }
        walker.iterate(a)
        return found
    }

    // Scope equality compares AST owners structurally, even when they are different blocks.
    private fun sameBlock(a: Node, b: Node) = a.scope === b.scope

    class ParentInfo(val parent: Node, val depth: Int)

    private fun removeIrrelevantStatements(
        relevantStatementSet: Set<Node>,
        statements: List<Expression>,
        parentInfo: MutableMap<Node, ParentInfo>,
    ) {
        val seen = identitySetOf<Node>()
        val irrelevantStatements = statements.filter {
            it !in relevantStatementSet && parentInfo[it]?.parent is Block && seen.add(it)
        }

        irrelevantStatements.forEach {
            val block = parentInfo[it]?.parent as Block
            val index = block.statements.indexOfFirst { statement -> statement === it }
            val cpgNthEdge: CpgNthEdge<Block, Expression> = CpgNthEdge(BLOCK__STATEMENTS, index)
            // The declaration's AST slot is the only removable membership; scope symbols remain registered.
            RemoveOperation.apply(block, it, cpgNthEdge, true, mutationContext)
        }

    }

    private fun getBlocks(statement: Expression): List<Block> {
        val statements = when (statement) {
            is Block -> listOf(statement)
            is DoWhile -> listOfNotNull(statement.statement)
            is While -> listOfNotNull(statement.statement)
            is For -> listOfNotNull(statement.statement)
            is ForEach -> listOfNotNull(statement.statement)
            is IfElse ->
                listOfNotNull(statement.thenStatement, statement.elseStatement)

            else -> listOf(statement)
        }
        return statements.filterIsInstance<Block>()
    }

    private fun reorderStatements(
        essentialNodeSet: Set<Node>,
        relevantStatements: List<Node>,
        parentMap: MutableMap<Node, ParentInfo>,
        parent: Block,
    ) {
        // Optional removals can leave obligatory wrapper blocks empty.
        if (parent.statements.isEmpty()) return

        val worklist = mutableListOf<Expression>()
        val done = mutableListOf<Expression>()
        val doneSet = identitySetOf<Node>()

        val relevantStatementsInThisBlock = relevantStatements.filter { parentMap[it]?.parent === parent }
        val blockStatementSet = relevantStatementsInThisBlock.toIdentitySet()

        // Candidates enter the worklist in DFG edge iteration order, which can differ between runs. Their position in the
        // block before this reordering is the final tie-breaker, so equally ranked statements keep their relative order.
        val originalPosition = IdentityHashMap<Node, Int>()
        parent.statements.forEachIndexed { index, statement -> originalPosition[statement] = index }
        val positionInBlock: (Node) -> Int = { statement ->
            originalPosition[statement]
                ?: throw TransformationException("Scheduled statement is not part of its block at ${parent.location}")
        }
        val allSuccessorsDone: (Node) -> Boolean = { statement ->
            statement.nextDFG.none { it in blockStatementSet && it !in doneSet }
        }
        relevantStatementsInThisBlock
            .filter(allSuccessorsDone)
            .map { it as Expression }
            .let { them -> worklist.addAll(them) }

        while (worklist.isNotEmpty()) {
            worklist.sortWith(compareStatement(essentialNodeSet, positionInBlock))
            val element = worklist.removeLast()
            if (!allSuccessorsDone(element)) {
                continue
            }
            done.add(0, element)
            doneSet.add(element)
            if (isBlockStatement(element)) {
                val innerBlocks = getBlocks(element)
                innerBlocks.forEach {
                    reorderStatements(essentialNodeSet, relevantStatements, parentMap, it)
                }
            }

            val seenPredecessors = identitySetOf<Node>()
            val newElements =
                element.prevDFG
                    .asSequence()
                    .filter { seenPredecessors.add(it) }
                    .filter { predecessor ->
                        predecessor in blockStatementSet && predecessor !in doneSet && worklist.none { it === predecessor }
                    }
                    .filter(allSuccessorsDone)
                    .map { it as Expression }
                    .toList()
            worklist.addAll(newElements)

        }

        // Every statement still in the block must be scheduled; replacing the statement list would otherwise drop it
        // from the AST while it stays connected in the EOG.
        if (done.size != parent.statements.size || parent.statements.any { it !in doneSet }) {
            throw TransformationException(
                "Incomplete DFG schedule at ${parent.location}: scheduled ${done.size} of ${parent.statements.size} statements"
            )
        }

        connectInScheduledOrder(parent, done)
        parent.statementEdges.clear()
        done.forEach { parent.statements.add(it) }
    }

    /**
     * Reconnects the EOG of [block] so that its statements are evaluated in [schedule] order.
     *
     * Inside a block, control passes from each statement to the entry of the next one, and from the last statement to
     * the block node, which CPG evaluates after the block's statements. Only those edges, and the edges entering the
     * first statement, are retargeted. Everything else stays: edges inside a statement, including those of nested blocks
     * that were already sorted, and edges by which a statement leaves the block abruptly, such as a return, a throw, or
     * a break or continue that targets an enclosing statement. Retargeting reuses the existing edge objects, so their
     * branch and reachability labels are kept.
     */
    private fun connectInScheduledOrder(block: Block, schedule: List<Expression>) {
        val original = block.statements.toList()
        if (original.indices.all { original[it] === schedule[it] }) return

        val entries = IdentityHashMap<Node, Node>()
        original.forEach { entries[it] = TransformationUtil.getEntry(it) }
        val first = original.first()
        val firstNodes = SubgraphWalker.flattenAST(first).toIdentitySet()
        val incoming = entries[first]!!.prevEOGEdges.filter { it.start !in firstNodes }

        // Identify every edge before retargeting any: afterwards, a statement no longer precedes its original successor.
        val passOn = IdentityHashMap<Node, List<EvaluationOrder>>()
        original.forEachIndexed { index, statement ->
            val next = original.getOrNull(index + 1)?.let { entries[it] } ?: block
            passOn[statement] = SubgraphWalker.flattenAST(statement).flatMap { node -> node.nextEOGEdges.filter { it.end === next } }
        }

        // Sorting must not change which statements can run. Control enters the block at its first statement and reaches
        // each later statement only if every statement before it completes normally, i.e. keeps an edge to its successor.
        // Once a statement such as `return` or `if (c) return a; else return b;` fails to complete, every statement after it
        // in the order is unreachable.
        fun reachedIn(order: List<Expression>): Map<Node, Boolean> {
            val reached = IdentityHashMap<Node, Boolean>()
            var current = incoming.isNotEmpty()
            for (statement in order) {
                reached[statement] = current
                current = current && passOn[statement]!!.isNotEmpty()
            }
            return reached
        }
        // The block node is entered from its last statement, so it is reached only if that statement is reached and completes.
        fun exitReachedIn(order: List<Expression>, reached: Map<Node, Boolean>): Boolean {
            val last = order.last()
            return reached[last]!! && passOn[last]!!.isNotEmpty()
        }
        val reachedBefore = reachedIn(original)
        val reachedAfter = reachedIn(schedule)
        val exitChanges = exitReachedIn(original, reachedBefore) != exitReachedIn(schedule, reachedAfter)
        val statementChanges = original.any { reachedBefore[it] != reachedAfter[it] }
        if (exitChanges || statementChanges) {
            throw TransformationException("DFG schedule at ${block.location} changes which statements are reachable")
        }

        incoming.forEach { TransformationUtil.retargetEogEdge(it, entries[schedule.first()]!!) }
        schedule.forEachIndexed { index, statement ->
            val next = schedule.getOrNull(index + 1)?.let { entries[it] } ?: block
            passOn[statement]!!.forEach { TransformationUtil.retargetEogEdge(it, next) }
        }
    }

    private fun extractRelevantStatements(
        essentialNodesOut: List<Expression>,
        parentInfo: MutableMap<Node, ParentInfo>,
    ): List<Node> {
        // Equal source regions retain discovery order; membership uses identity so equal nodes stay distinct.
        val relevantNodes = mutableListOf<Node>()
        val seen = identitySetOf<Node>()
        val recordNode: (Node) -> Unit = { node -> if (seen.add(node)) relevantNodes.add(node) }

        // A relevant loop, if or try depends on what its header reads, so the values read there are needed as well.
        // A header can make a statement inside an enclosing loop relevant, so repeat until nothing new is added.
        var seeds: List<Node> = essentialNodesOut.filterNot(::isBlockStatement)
        do {
            // block statements may have non-essential incoming dfg edges
            worklist(seeds, recordNode, { node ->
                node.prevDFG.filter { it is Expression && it !is Block && it !in seen }
            })

            // block statements containing relevant nodes are relevant by extension
            val seenParents = identitySetOf<Node>()
            val parents = relevantNodes.mapNotNull { parentInfo[it]?.parent }.filter { seenParents.add(it) }
            worklist(parents, recordNode, { node ->
                val parent = parentInfo[node]?.parent
                if (parent is Expression) listOf(parent) else emptyList()
            })

            seeds = relevantNodes.flatMap(::headerExpressions).filterNot { it in seen }
        } while (seeds.isNotEmpty())

        return relevantNodes.sortedBy { it.location?.region }
    }

    private fun <T, R> worklist(
        initList: List<T>, f: (T) -> R, successors: (T) -> Collection<T>?,
        succFilter: (T, R) -> Boolean = { _: T, _: R -> true },
    ) {
        val pending = initList.toMutableList()
        while (pending.isNotEmpty()) {
            val el = pending.removeAt(0)
            val result = f(el)
            successors(el)?.filter { successor -> pending.none { it === successor } }
                ?.filter { succFilter(it, result) }
                ?.let { them -> pending.addAll(0, them) }
        }
    }


    private fun headerExpressions(node: Node): List<Node> = when (node) {
        is While -> listOfNotNull(node.condition)
        is DoWhile -> listOfNotNull(node.condition)
        is For -> listOfNotNull(node.condition)
        is IfElse -> listOfNotNull(node.condition)
        is ForEach -> listOfNotNull(node.iterable)
        is Try -> node.resources
        else -> emptyList()
    }

    private fun isBlockStatement(node: Node): Boolean {
        return when (node) {
            is Block, is While, is DoWhile, is For, is ForEach, is IfElse -> {
                true
            }

            else -> false
        }

    }

    private fun isLocal(node: Node, reference: Node): Boolean {
        return node.location != null && node.location!!.artifactLocation == reference.location?.artifactLocation

    }

    private fun extractEssentialNodes(
        node: Expression,
        essentialNodes: MutableList<Expression>,
    ): Boolean {
        /*
            Mark the following nodes as essential:
            - method calls
            - assignments to fields
            - ...nodes with side effects
            - and blocks that contain essential nodes

            not necessarily essential (includes, but not limited to):
            - control statements
            - variable declarations
        */

        when (node) {
            is Switch, is Synchronized -> {
                // Keep these opaque: sorting across case labels or monitor boundaries is unsafe.
                essentialNodes.add(node)
                return true
            }

            is Block, is ForEach, is Label -> {
                val children = when (node) {
                    is Block -> node.statements
                    is ForEach -> listOfNotNull(node.variable, node.iterable, node.statement)
                    is Label -> listOfNotNull(node.subStatement)
                    else -> error("Expected a block, enhanced for loop, or label")
                }
                val essentialChildren = children.filter { extractEssentialNodes(it, essentialNodes) }
                val isEssential = essentialChildren.isNotEmpty()
                if (isEssential) {
                    essentialNodes.add(node)
                    for (i in essentialChildren.indices) {
                        for (j in i + 1 until essentialChildren.size) {
                            essentialChildren[i].nextDFGEdges.add(essentialChildren[j])
                        }
                    }
                }
                return isEssential
            }

            is While -> {
                val children = listOfNotNull(node.condition, node.statement)
                val isEssential = children.map { extractEssentialNodes(it, essentialNodes) }.any { it }
                if (isEssential) {
                    essentialNodes.add(node)
                    node.condition?.let { essentialNodes.add(it) }
                }
                return isEssential
            }

            is DoWhile -> {
                val children = listOfNotNull(node.condition, node.statement)
                val isEssential = children.map { extractEssentialNodes(it, essentialNodes) }.any { it }
                if (isEssential) {
                    essentialNodes.add(node)
                    node.condition?.let { essentialNodes.add(it) }
                }
                return isEssential
            }

            // Assertions can throw and evaluate condition/message expressions unless explicitly removed.
            is Assert, is Return, is Call, is Throw -> {
                essentialNodes.add(node)
                return true
            }

            is BinaryOperator -> {
                val children = listOfNotNull(node.lhs, node.rhs)
                val isEssential = children.map { extractEssentialNodes(it, essentialNodes) }.any { it }
                if (isEssential) {
                    essentialNodes.add(node)
                }
                return isEssential
            }

            is UnaryOperator -> {
                if (extractEssentialNodes(node.input, essentialNodes)) {
                    essentialNodes.add(node)
                    return true
                }
                return false
            }

            is ArrayConstruction -> {
                // An array's assignments only expose its initializer, not its dimensions.
                val children = node.dimensions + listOfNotNull(node.initializer)
                val isEssential = children.map { extractEssentialNodes(it, essentialNodes) }.any { it }
                if (isEssential) {
                    essentialNodes.add(node)
                    return true
                }
            }

            is AssignmentHolder -> {
                val containsFieldAssignment = node.assignments
                    .filterNot { it.target === node }
                    .any { assignment ->
                        extractEssentialNodes(assignment.target as Expression, essentialNodes)
                    }
                if (containsFieldAssignment) {
                    essentialNodes.add(node)
                    return true
                }

                val containsEssentialExpression = node.assignments.any { assignment ->
                    extractEssentialNodes(assignment.value, essentialNodes)
                }
                if (containsEssentialExpression) {
                    essentialNodes.add(node)
                    return true
                }
                return false
            }

            is MemberAccess -> {
                // Reading an unused field still evaluates its receiver, which may have side effects.
                val hasEssentialBase = extractEssentialNodes(node.base, essentialNodes)
                // is this reference used to write a non-local value? Maybe there is a better way to do it
                val isEssential = hasEssentialBase || node.access in listOf(AccessValues.WRITE, AccessValues.READWRITE)

                if (isEssential) essentialNodes.add(node)
                return isEssential
            }

            is Reference -> {
                // A static field named without a qualifier is a plain reference, not a member access. Writing it is
                // still visible outside this method, so it must be kept like any other field write.
                val isEssential = node.isStaticAccess && node.access in listOf(AccessValues.WRITE, AccessValues.READWRITE)

                if (isEssential) essentialNodes.add(node)
                return isEssential
            }

            is Subscription -> {
                return true
            }

            is IfElse -> {
                val children = listOfNotNull(node.condition, node.thenStatement, node.elseStatement)
                val isEssential = children.map { extractEssentialNodes(it, essentialNodes) }.any { it }
                if (isEssential) {
                    essentialNodes.add(node)
                    node.condition?.let { essentialNodes.add(it) }
                }
                return isEssential
            }

            is For -> {
                val children =
                    listOfNotNull(node.initializerStatement, node.condition, node.iterationStatement, node.statement)
                val isEssential = children.map { extractEssentialNodes(it, essentialNodes) }.any { it }
                if (isEssential) {
                    listOfNotNull(node, node.initializerStatement, node.condition, node.iterationStatement)
                        .forEach { essentialNodes.add(it) }
                }
                return isEssential
            }

            is Try -> {
                val children = mutableListOf<Expression>()
                children.addAll(node.resources)
                node.tryBlock?.let { children.add(it) }
                children.addAll(node.catchClauses)
                node.finallyBlock?.let { children.add(it) }
                val isEssential = children.map { extractEssentialNodes(it, essentialNodes) }.any { it }
                if (isEssential) {
                    essentialNodes.add(node)
                    essentialNodes.addAll(children)
                }
                return isEssential
            }

            is CatchClause -> {
                return node.body != null && extractEssentialNodes(node.body!!, essentialNodes)
            }

            is Break, is Continue -> {
                essentialNodes.add(node)
                return true
            }

            is Conditional -> {
                val children = listOfNotNull(node.condition, node.thenExpression, node.elseExpression)
                val isEssential = children.map { extractEssentialNodes(it, essentialNodes) }.any { it }
                if (isEssential) {
                    essentialNodes.add(node)
                    return true
                }
            }

            is DeclarationStatement -> {
                val children = node.declarations.filterIsInstance<Variable>().mapNotNull { it.initializer }
                val isEssential = children.map { extractEssentialNodes(it, essentialNodes) }.any { it }
                if (isEssential) {
                    essentialNodes.add(node)
                    return true
                }
            }


            is InitializerList -> {
                // Initializer elements are evaluated even when the resulting array is unused.
                val isEssential = node.initializers.map { extractEssentialNodes(it, essentialNodes) }.any { it }
                if (isEssential) {
                    essentialNodes.add(node)
                    return true
                }
            }

            is Cast -> {
                val children = listOfNotNull(node.expression)
                val isEssential = children.map { extractEssentialNodes(it, essentialNodes) }.any { it }
                if (isEssential) {
                    essentialNodes.add(node)
                    return true
                }
            }

            else -> return false
        }
        return false
    }

    private fun compareStatement(
        essentialNodes: Set<Node>,
        positionInBlock: (Node) -> Int,
    ): (Expression, Expression) -> Int {
        return lambda@{ n1, n2 ->
            val byType = getSortIndexByType(n1, essentialNodes) - getSortIndexByType(n2, essentialNodes)
            if (byType != 0) return@lambda byType

            val first = statementTokenNodes(n1)
            val second = statementTokenNodes(n2)
            val byTokens = compareTokenSequence(first.nodes, second.nodes)
            if (byTokens != 0) return@lambda byTokens

            val bySize = first.nodeCount - second.nodeCount
            if (bySize != 0) return@lambda bySize

            // The schedule is built backwards from the last candidate, so the statement that was later in the block stays later.
            return@lambda positionInBlock(n1) - positionInBlock(n2)
        }
    }

    private fun getSortIndexByType(node: Node, essentialNodes: Set<Node>): Int =
        when (node) {
            // A statement that always leaves the block must stay last, or the statements scheduled after it become
            // unreachable. This applies to the jump itself; a statement that only contains one, such as `if (c) break;`,
            // can also complete normally and is ranked like any other statement.
            is Return, is Break, is Continue, is Throw -> 2
            !in essentialNodes -> 1
            else -> 0
        }

    private data class StatementTokenNodes(val nodes: List<AstNode>, val nodeCount: Int)

    private fun statementTokenNodes(root: AstNode): StatementTokenNodes {
        // Keep counting all nodes for the existing size tie-breaker, even where tokenization skips a subtree.
        val nodes = mutableListOf<AstNode>()
        var nodeCount = 0
        var skippedRoot =
            generateSequence(root.astParent) { it.astParent }.firstOrNull(CpgTokenizer::isSynthesizedMethodReference)
        NodeOrderStrategy().walk(root, { node ->
            nodeCount++
            if (skippedRoot == null) {
                if (CpgTokenizer.isSynthesizedMethodReference(node)) skippedRoot = node
                else nodes.add(node)
            }
        }, { node ->
            if (node === skippedRoot) skippedRoot = null
        })
        return StatementTokenNodes(nodes, nodeCount)
    }

    private fun tokenOrdinals(nodes: List<AstNode>): Sequence<Int> = sequence {
        val tokenizer = CpgTokenizer(mutationContext)

        for (node in nodes) {
            val token = tokenizer.visit(node).orElse(null) ?: continue
            val type = token.type
            yield(if (type is CpgTokenType) type.ordinal else 0)
        }
    }

    private fun compareTokenSequence(nodes1: List<AstNode>, nodes2: List<AstNode>): Int {
        val tokens1 = tokenOrdinals(nodes1).iterator()
        val tokens2 = tokenOrdinals(nodes2).iterator()

        while (tokens1.hasNext() && tokens2.hasNext()) {
            val compare = tokens1.next() - tokens2.next()
            if (compare != 0) return compare
        }
        return if (tokens1.hasNext()) 1
        else if (tokens2.hasNext()) -1
        else 0

    }


    private fun getMovableStatements(
        statement: Node?,
        parent: Node?,
        parentInfo: MutableMap<Node, ParentInfo>,
        depth: Int = 0,
    ): List<Expression> {
        if (statement == null) return mutableListOf()

        val statements: List<Expression> = when (statement) {
            is Function -> {
                val children = statement.parameters.toMutableList<Node>()
                children.add(statement.body!!)
                children.flatMap { getMovableStatements(it, statement, parentInfo, depth + 1) }
            }

            is Block -> {
                val result =
                    statement.statements.flatMap { getMovableStatements(it, statement, parentInfo, depth + 1) }
                        .toMutableList()
                if (parent is Block) {
                    // inner block without control statement that would enforce it
                    result.add(statement)
                }
                result
            }

            is While -> {
                val result: MutableList<Expression> =
                    listOfNotNull(statement, statement.statement!!, statement.condition as Expression).toMutableList()
                result.addAll(getMovableStatements(statement.statement, statement, parentInfo, depth + 1))
                result
            }

            is DoWhile -> {
                val result: MutableList<Expression> =
                    listOfNotNull(statement, statement.statement, statement.condition as Expression).toMutableList()
                result.addAll(getMovableStatements(statement.statement, statement, parentInfo, depth + 1))
                result
            }

            is For -> {
                val result: MutableList<Expression> = listOfNotNull(
                    statement,
                    statement.initializerStatement,
                    statement.condition,
                    statement.iterationStatement
                ).flatMap {
                    // The assignments of a comma-separated header must be movable individually.
                    if (it is ExpressionList) getMovableStatements(it, statement, parentInfo, depth + 1) else listOf(it)
                }.toMutableList()
                result.addAll(getMovableStatements(statement.statement, statement, parentInfo, depth + 1))
                result
            }

            is ExpressionList -> {
                val result = statement.expressions.flatMap { getMovableStatements(it, statement, parentInfo, depth + 1) }
                    .toMutableList()
                result.add(statement)
                result
            }

            is ForEach -> {
                val result: MutableList<Expression> = listOfNotNull(
                    statement,
                    statement.variable,
                    statement.iterable
                ).toMutableList()
                result.addAll(getMovableStatements(statement.statement, statement, parentInfo, depth + 1))
                result
            }

            is IfElse -> {
                val result = mutableListOf(statement, statement.condition as Expression)
                result.addAll(getMovableStatements(statement.thenStatement, statement, parentInfo, depth + 1))
                result.addAll(getMovableStatements(statement.elseStatement, statement, parentInfo, depth + 1))
                result
            }

            is Try -> {
                val result = mutableListOf<Expression>(statement)
                val children = mutableListOf<Expression>()
                listOfNotNull(statement.tryBlock, statement.finallyBlock).forEach { children.add(it) }
                children.addAll(statement.resources)
                children.addAll(statement.catchClauses)
                children.flatMap { getMovableStatements(it, statement, parentInfo, depth + 1) }
                    .forEach { result.add(it) }
                result
            }

            is Lambda -> {
                getMovableStatements(statement.function, statement, parentInfo, depth + 1)
            }

            is Call -> {
                val children = mutableListOf<Node>()
                statement.callee.let { if (it != null) children.add(it) }
                children.addAll(statement.parameters)
                val result =
                    children.flatMap { getMovableStatements(it, statement, parentInfo, depth + 1) }.toMutableList()
                result.add(statement)
                result
            }

            is Expression -> {
                listOf(statement)
            }


            // only here to create entry in parentInfo
            else -> listOf()

        }
        if (parent != null) {
            parentInfo[statement] = ParentInfo(parent, depth)
        }
        statements.filter { !parentInfo.containsKey(it) }.forEach { parentInfo[it] = ParentInfo(statement, depth + 1) }

        return statements
    }

    private fun handle(node: Node): Boolean {
        var change = false

        state = State()
        // base state is the combination of all nextEOG states
        node.nextEOG.mapNotNull { stateSafe[it] }
            .forEach { state.putAll(it) }

        when (node) {
            is Reference -> {
                change = state.registerReference(node)
            }

            // NewExpression is AssignmentHolder, but not usable for this analysis
            is New -> {}


            is AssignmentHolder -> {
                if (node is Variable && node.initializer == null) {
                    // include a fake assignment with the value null
                    change = state.registerAssignment(
                        Assignment(
                            Literal<IncompleteType>().let { it.value = null; it },
                            node,
                            node
                        ), node
                    )
                } else {
                    change =
                        node.assignments
                            // cannot handle Array accesses
                            .filterNot { it.target is Subscription }
                            .map { assignment: Assignment -> state.registerAssignment(assignment, node) }
                            .fold(false, Boolean::or)
                }
            }

            is UnaryOperator -> {
                handleUnaryOperator(node)
            }
        }

        if (!change && (node in stateSafe && stateSafe[node] == state)) {
            // no change
            return false
        }

        stateSafe[node] = state.copy()
        return true
    }

    private fun handleUnaryOperator(node: UnaryOperator) {
        if (!arrayOf("++", "--").contains(node.operatorCode)) return
        val reference = node.input
        if (reference !is Reference) return
        val declaration = reference.refersTo
        if (declaration !is ValueDeclaration) return

        val assignment = assignments.getOrPut(node) { IdentityHashMap() }.getOrPut(declaration) {
            val referenceParent = reference.astParent
            val operatorParent = node.astParent
            val expr = Assign()
            expr.lhs = mutableListOf(reference)
            expr.rhs = mutableListOf(node)
            // This assignment is for DFG analysis only; the operand slots do not own the original AST nodes.
            reference.astParent = referenceParent
            node.astParent = operatorParent
            Assignment(node, declaration, expr)
        }
        state.registerAssignment(assignment, node)
    }


    /**
     * This class saves all data concerning the visibility and usage of variables at a statement in a method.
     *
     * Unlike the sorter's other node collections, it keys declarations by equality on purpose. CPG can resolve the
     * references of one variable to several inferred declarations that compare equal, e.g. several location-less
     * `Field mMin` objects in one record, so identity keys would split the variable and lose dependencies between its
     * reads and writes. `Field.equals` compares only name, modifiers and whether it is a definition, so equally named fields
     * of different records also share an entry; that adds dependencies, which keeps the sort conservative.
     */
    private class State : HashMap<Declaration, VariableData> {
        constructor()

        constructor(copyMap: Map<Declaration, VariableData>) : super(copyMap)


        override fun get(key: Declaration): VariableData {
            return super.computeIfAbsent(key) { VariableData() }
        }

        override fun putAll(from: Map<out Declaration, VariableData>) {
            from.entries.forEach {
                val info: VariableData = this[it.key]
                info.merge(it.value)
            }
        }

        fun copy(): State {
            val copyMap: Map<Declaration, VariableData> = this.toMap()
            return State(copyMap)
        }

        fun registerAssignment(assignment: Assignment, node: de.fraunhofer.aisec.cpg.graph.Node): Boolean {
            val target = assignment.target.let { if (it is Reference) it.refersTo else it }
            return this[target]?.resolve(node) ?: false
        }

        fun registerReference(reference: Reference): Boolean {
            // may be class or enum reference
            if (reference.refersTo !is ValueDeclaration || reference.refersTo is Function) return false
            return this[reference.refersTo]?.register(reference) ?: false
        }

        companion object {
            private const val serialVersionUID: Long = -6688414070734477497L
        }

    }

    /**
     * This class saves all data concerning a local variable.
     */
    private class VariableData {
        private val currentReferences: MutableSet<Reference> = identitySetOf()
        private var currentAssignments: MutableList<Node> = mutableListOf()
        private var currentDeclaration: ValueDeclaration? = null
        val references: MutableList<Reference> = mutableListOf()
        val assignments: MutableList<Node> = mutableListOf()

        fun resolve(node: Node): Boolean {
            val change = currentReferences
                .filterNot { reference: Reference -> reference.prevDFGEdges.any { it.start === node } }
                .map { reference ->
                    node.nextDFGEdges.add(reference)
                    true
                }.any()

            if (assignments.none { it === node }) assignments.add(node)
            currentAssignments.filter { node !== it }.forEach { node.nextDFGEdges.add(it) }
            currentAssignments.clear()

            // if it IS a declaration, then from this point on the variable is undefined yet
            if (node !is ValueDeclaration) currentAssignments.add(node)

            currentReferences.clear()
            return change
        }

        fun register(reference: Reference): Boolean {
            currentReferences.add(reference)
            if (references.none { it === reference }) {
                references.add(reference)
            }

            return currentAssignments.map {
                // reference must resolve before the next assignment
                if (it.prevDFGEdges.any { edge -> edge.start === reference }) {
                    return false
                }
                reference.nextDFGEdges.add(it) // read-write dependency
                return true
            }.fold(false, Boolean::or)
        }

        fun merge(other: VariableData?) {
            if (Objects.isNull(currentDeclaration)) {
                currentDeclaration = other!!.currentDeclaration
            }
            currentReferences.addAll(other!!.currentReferences)
            currentAssignments.addMissing(other.currentAssignments)
            references.addMissing(other.references)
            assignments.addMissing(other.assignments)
        }


        override fun equals(other: Any?): Boolean {
            return other is VariableData &&
                    currentReferences == other.currentReferences &&
                    sameNodes(currentAssignments, other.currentAssignments) &&
                    sameNodes(references, other.references) &&
                    sameNodes(assignments, other.assignments)
        }

        override fun hashCode(): Int {
            return javaClass.hashCode()
        }

        private fun <T : Node> MutableList<T>.addMissing(elements: List<T>) {
            addAll(elements.filter { element -> none { it === element } })
        }

        private fun sameNodes(first: List<Node>, second: List<Node>): Boolean {
            return first.size == second.size && first.indices.all { first[it] === second[it] }
        }

    }
}
