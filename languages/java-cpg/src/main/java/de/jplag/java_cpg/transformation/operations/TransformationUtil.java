package de.jplag.java_cpg.transformation.operations;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import de.fraunhofer.aisec.cpg.TranslationContext;
import de.fraunhofer.aisec.cpg.graph.AstNode;
import de.fraunhofer.aisec.cpg.graph.Node;
import de.fraunhofer.aisec.cpg.graph.declarations.Declaration;
import de.fraunhofer.aisec.cpg.graph.edges.flows.EvaluationOrder;
import de.fraunhofer.aisec.cpg.graph.expressions.Block;
import de.fraunhofer.aisec.cpg.graph.expressions.Break;
import de.fraunhofer.aisec.cpg.graph.expressions.Continue;
import de.fraunhofer.aisec.cpg.graph.expressions.Goto;
import de.fraunhofer.aisec.cpg.graph.expressions.Return;
import de.fraunhofer.aisec.cpg.graph.expressions.Throw;
import de.fraunhofer.aisec.cpg.graph.scopes.Scope;
import de.fraunhofer.aisec.cpg.helpers.SubgraphWalker;
import de.jplag.java_cpg.transformation.GraphTransformation;
import de.jplag.java_cpg.transformation.TransformationException;

/**
 * This class is a collection of auxiliary methods related to {@link GraphTransformation}s.
 */
public final class TransformationUtil {

    private static final Logger logger = LoggerFactory.getLogger(TransformationUtil.class);
    private static final int EOG_APPEND = -1;

    private TransformationUtil() {
        /* should not be instantiated */
    }

    static void moveToParentScope(TranslationContext ctx, Node parent, AstNode child) {
        Scope parentScope = Objects.requireNonNullElse(ctx.getScopeManager().lookupScope(parent), parent.getScope());
        Scope previousScope = child.getScope();
        if (previousScope == parentScope) {
            return;
        }

        // Nested scopes must keep their own bindings, only nodes sharing the moved root's enclosing scope should move.
        for (AstNode node : SubgraphWalker.INSTANCE.flattenAST(child, ignored -> false)) {
            if (node.getScope() != previousScope) {
                continue;
            }
            // Changing node.scope does not update symbol tables
            if (node instanceof Declaration declaration && previousScope != null) {
                List<Declaration> declarations = previousScope.getSymbols().get(declaration.getSymbol());
                if (declarations != null && declarations.removeIf(candidate -> candidate == declaration)) {
                    parentScope.addSymbol(ctx, declaration.getSymbol(), declaration);
                }
            }
            node.setScope(parentScope);
            Scope nestedScope = ctx.getScopeManager().lookupScope(node);
            if (nestedScope != null) {
                changeScopeParent(nestedScope, parentScope);
            }
        }
    }

    private static void changeScopeParent(Scope scope, Scope parent) {
        if (scope.getParent() == parent) {
            return;
        }
        // CPG's parent setter does not maintain child lists, so both sides of the relationship must be updated
        if (scope.getParent() != null) {
            scope.getParent().getChildren().removeIf(candidate -> candidate == scope);
        }
        scope.setParent(parent);
        parent.getChildren().add(scope);
    }

    /**
     * Gets the {@link SubgraphWalker.Border} of the given node's sub-AST that links to outer nodes via EOG edges.
     * @param astRoot the root of the sub-AST
     * @return the EOG {@link SubgraphWalker.Border} of the AST
     */
    public static SubgraphWalker.Border getEogBorders(AstNode astRoot) {
        SubgraphWalker.Border result;
        if (astRoot instanceof Block block && !block.getStatements().isEmpty() && block.getNextEOG().isEmpty() && block.getPrevEOG().isEmpty()) {
            result = new SubgraphWalker.Border();
            SubgraphWalker.Border firstStatementBorder = getEogBorders(block.get(0));
            result.setEntries(firstStatementBorder.getEntries());
            SubgraphWalker.Border lastStatementBorder = getEogBorders(block.get(block.getStatements().size() - 1));
            result.setExits(lastStatementBorder.getExits());
        } else {
            result = getEogPathBorder(astRoot);
            if (result.getEntries().isEmpty()) {
                // With no boundary in this direction, the worklist cannot leave the flattened AST.
                result.getEntries().addAll(worklist(List.<Node>of(astRoot), Node::getPrevEOG).stream().map(AstNode.class::cast).toList());
            }
            if (result.getExits().isEmpty()) {
                result.getExits().addAll(worklist(List.<Node>of(astRoot), Node::getNextEOG).stream().map(AstNode.class::cast).toList());
            }

        }

        checkBorder(astRoot, result);

        return result;
    }

    /**
     * Finds the nodes of a sub-AST at which the EOG enters it from outside or leaves it.
     * <p>
     * CPG's {@code SubgraphWalker.getEOGPathEdges} computes the same border but tests membership with {@code equals}.
     * Distinct nodes can be equal, for example two blocks with the same source location after a loop conversion, so a
     * neighbor outside the subtree could count as inside and its border would be missed. This version compares nodes by
     * identity.
     * @param astRoot the root of the sub-AST
     * @return the nodes with an incoming EOG edge from outside the sub-AST as entries, and those with an outgoing edge to
     * outside as exits
     */
    private static SubgraphWalker.Border getEogPathBorder(AstNode astRoot) {
        List<AstNode> eogNodes = SubgraphWalker.INSTANCE.flattenAST(astRoot, node -> false).stream()
                .filter(node -> !node.getPrevEOG().isEmpty() || !node.getNextEOG().isEmpty()).toList();
        Set<Node> inside = Collections.newSetFromMap(new IdentityHashMap<>());
        inside.addAll(eogNodes);

        var border = new SubgraphWalker.Border();
        border.setEntries(eogNodes.stream().filter(node -> node.getPrevEOG().stream().anyMatch(previous -> !inside.contains(previous)))
                .collect(Collectors.toCollection(ArrayList::new)));
        border.setExits(eogNodes.stream().filter(node -> node.getNextEOG().stream().anyMatch(next -> !inside.contains(next)))
                .collect(Collectors.toCollection(ArrayList::new)));
        return border;
    }

    private static void checkBorder(Node astRoot, SubgraphWalker.Border result) {
        if (result.getEntries().isEmpty()) {
            logger.debug("AST subtree of {} has no EOG entry", astRoot);
        } else if (result.getEntries().size() > 1) {
            logger.debug("AST subtree of {} has multiple EOG entries", astRoot);
        }
    }

    static void checkReplacementExits(AstNode original, AstNode replacement, GraphMutationContext mutationContext) {
        List<AstNode> exits = getEogBorders(replacement).getExits();
        // Distinct replacement exits need a mapping; broadcasting would invent paths between branches.
        if (exits.size() > 1 && getExitEdges(original, getEogBorders(original).getExits()).stream()
                .filter(edge -> edge.getEnd() != mutationContext.getDummyNeighbor())
                .anyMatch(edge -> exits.stream().noneMatch(exit -> exit == edge.getStart()))) {
            throw new TransformationException("Replacing multiple EOG exits requires an explicit exit mapping");
        }
    }

    static void transferEogSuccessor(AstNode original, AstNode replacement, GraphMutationContext mutationContext) {
        checkReplacementExits(original, replacement, mutationContext);
        List<AstNode> replacementExits = getEogBorders(replacement).getExits();

        List<DetachedEdge> outgoing = disconnectSuccessors(original, getEogBorders(original).getExits(), mutationContext);
        disconnectSuccessors(replacement, replacementExits, mutationContext);

        outgoing.forEach(edge -> edge.clear(mutationContext));
        replacementExits.forEach(exit -> clearDummyNeighbors(exit, mutationContext));

        if (replacementExits.isEmpty()) {
            return;
        }

        for (DetachedEdge edge : outgoing) {
            EvaluationOrder connection = edge.boundary();
            if (replacementExits.size() == 1) {
                connection.setStart(replacementExits.getFirst());
            }
            connectEogEdge(connection, mutationContext);
        }

    }

    static void transferEogPredecessor(AstNode original, AstNode replacement, GraphMutationContext mutationContext) {
        Node originalEntry = getEntry(original);
        Node replacementEntry = getEntry(replacement);
        // A moved node must be replaced at its current location, not at a saved earlier boundary.
        List<DetachedEdge> incoming = disconnectPredecessors(original, originalEntry, mutationContext);
        disconnectPredecessors(replacement, replacementEntry, mutationContext);
        // Clearing during each reconnection would erase earlier join predecessors.
        getEntryEdges(replacement, replacementEntry).forEach(TransformationUtil::removeEogEdge);

        for (DetachedEdge edge : incoming) {
            retargetEogEdge(edge.outgoing(), replacementEntry);
            edge.clear(mutationContext);
        }
    }

    /**
     * Changes an EOG edge's target while maintaining reciprocal adjacency.
     * @param edge the attached EOG edge
     * @param target the new target
     * @throws TransformationException if the original edge is not uniquely attached at both endpoints
     */
    public static void retargetEogEdge(EvaluationOrder edge, Node target) {
        if (edge.getEnd() == target) {
            return;
        }

        int outgoingPosition = identityPosition(edge.getStart().getNextEOGEdges(), edge);
        if (outgoingPosition == EOG_APPEND) {
            throw new TransformationException("Cannot retarget a detached EOG edge");
        }
        removeEogEdge(edge);
        edge.setEnd(target);
        attachEogEdge(edge, outgoingPosition, EOG_APPEND);
    }

    /**
     * Changes an attached EOG edge's source without changing its position among the target's incoming edges.
     * @param edge the attached EOG edge
     * @param source the new source
     * @throws TransformationException if the original edge is not uniquely attached at both endpoints
     */
    public static void retargetEogStart(EvaluationOrder edge, Node source) {
        if (edge.getStart() == source) {
            return;
        }

        int incomingPosition = identityPosition(edge.getEnd().getPrevEOGEdges(), edge);
        if (incomingPosition == EOG_APPEND) {
            throw new TransformationException("Cannot retarget a detached EOG edge");
        }
        removeEogEdge(edge);
        edge.setStart(source);
        attachEogEdge(edge, EOG_APPEND, incomingPosition);
    }

    private static List<DetachedEdge> disconnectSuccessors(AstNode node, Collection<? extends Node> exits, GraphMutationContext mutationContext) {
        // Each operation captures its current boundary; replaying saved edges can reconnect an earlier location.
        return detachEdges(getExitEdges(node, exits), mutationContext);
    }

    /* package-private */ static List<DetachedEdge> disconnectPredecessors(AstNode node, Node entry, GraphMutationContext mutationContext) {
        return detachEdges(getEntryEdges(node, entry), mutationContext);
    }

    private static List<DetachedEdge> detachEdges(Collection<EvaluationOrder> edges, GraphMutationContext mutationContext) {
        var dummy = mutationContext.getDummyNeighbor();
        return edges.stream().filter(edge -> edge.getStart() != dummy && edge.getEnd() != dummy)
                .map(edge -> DetachedEdge.detach(edge, mutationContext)).toList();
    }

    private record DetachedEdge(EvaluationOrder boundary, EvaluationOrder outgoing, EvaluationOrder incoming) {
        private static DetachedEdge detach(EvaluationOrder edge, GraphMutationContext mutationContext) {
            Node dummy = mutationContext.getDummyNeighbor();
            Node target = edge.getEnd();
            int outgoingPosition = identityPosition(edge.getStart().getNextEOGEdges(), edge);
            int incomingPosition = identityPosition(target.getPrevEOGEdges(), edge);
            EvaluationOrder boundary = copyEogEdge(edge);

            removeEogEdge(edge);
            edge.setEnd(dummy);
            EvaluationOrder incoming = copyEogEdge(boundary);
            incoming.setStart(dummy);

            // Each real endpoint keeps its own traversal order; the dummy's order is independent.
            attachEogEdge(edge, outgoingPosition, EOG_APPEND);
            attachEogEdge(incoming, EOG_APPEND, incomingPosition);
            mutationContext.rememberDetachedIncomingHalf(edge, incoming);
            return new DetachedEdge(boundary, edge, incoming);
        }

        private void clear(GraphMutationContext mutationContext) {
            var dummy = mutationContext.getDummyNeighbor();

            // Repeated cuts can have identical endpoints, so consume the exact halves, not an endpoint lookup.
            if (outgoing.getEnd() == dummy) {
                removeEogEdge(outgoing);
            }

            if (incoming.getStart() == dummy) {
                removeEogEdge(incoming);
            }
        }
    }

    private static void clearDummyNeighbors(Node node, GraphMutationContext mutationContext) {
        var dummy = mutationContext.getDummyNeighbor();

        // A moved subtree is reattached here; keep the opposite halves for its old context's reconnection.
        for (EvaluationOrder edge : List.copyOf(node.getPrevEOGEdges())) {
            if (edge.getStart() == dummy) {
                removeEogEdge(edge);
            }
        }

        for (EvaluationOrder edge : List.copyOf(node.getNextEOGEdges())) {
            if (edge.getEnd() == dummy) {
                removeEogEdge(edge);
            }
        }
    }

    /**
     * Disconnects the node from its surrounding EOG and connects each external predecessor directly to each external
     * successor.
     * @param node the subtree to remove from the evaluation flow
     * @param mutationContext graph mutation state owned by this translation
     */
    static void removeFromEog(AstNode node, GraphMutationContext mutationContext) {
        // First detach the incoming and outgoing edges for the node:
        List<DetachedEdge> incoming = disconnectPredecessors(node, getEntry(node), mutationContext);
        List<DetachedEdge> outgoing = disconnectSuccessors(node, getEogBorders(node).getExits(), mutationContext);

        // Combine every incoming edge with every outgoing edge to form new edges:
        for (DetachedEdge incomingEdge : incoming) {
            for (DetachedEdge outgoingEdge : outgoing) {
                EvaluationOrder connection = copyEogEdge(incomingEdge.boundary());
                connection.setEnd(outgoingEdge.boundary().getEnd());
                connection.setUnreachable(connection.getUnreachable() || outgoingEdge.boundary().getUnreachable());
                connectEogEdge(connection, mutationContext);
            }
        }

        for (DetachedEdge edge : incoming) {
            edge.clear(mutationContext);
        }

        for (DetachedEdge edge : outgoing) {
            edge.clear(mutationContext);
        }
    }

    /**
     * Gets the first EOG entry {@link Node} of the given {@link Node}.
     * @param node the node
     * @return the EOG entry node
     */
    public static AstNode getEntry(AstNode node) {
        return getEogBorders(node).getEntries().getFirst();
    }

    /**
     * Gets the EOG entry edges to the AST subtree represented by astParent, that connect to the given entry node.
     * @param astParent the root of the AST subtree
     * @param entry the EOG entry to the astParent
     * @return the entry edges
     */
    @NotNull
    public static List<EvaluationOrder> getEntryEdges(AstNode astParent, Node entry) {
        List<AstNode> astNodes = SubgraphWalker.INSTANCE.flattenAST(astParent, ignored -> false);
        return entry.getPrevEOGEdges().stream().filter(edge -> astNodes.stream().noneMatch(node -> node == edge.getStart())).toList();
    }

    /**
     * Gets the EOG exit edges to the AST subtree represented by astParent, that connect to the given exit node.
     * @param astParent the root of the AST subtree
     * @param exits the EOG exit nodes of the astParent
     * @return the exit edges
     */
    @NotNull
    public static List<EvaluationOrder> getExitEdges(AstNode astParent, Collection<? extends Node> exits) {
        List<AstNode> astNodes = SubgraphWalker.INSTANCE.flattenAST(astParent, ignored -> false);
        return exits.stream().flatMap(exit -> exit.getNextEOGEdges().stream()).filter(
                edge -> astParent instanceof Block && edge.getEnd() == astParent || astNodes.stream().noneMatch(node -> node == edge.getEnd()))
                .toList();

    }

    private static List<AstNode> normalExits(AstNode node) {
        return getEogBorders(node).getExits().stream().filter(exit -> !(exit instanceof Return || exit instanceof Break || exit instanceof Continue
                || exit instanceof Goto || exit instanceof Throw)).toList();
    }

    /**
     * Inserts the given {@link Node} before the given newSuccessor {@link Node} in the EOG graph.
     * @param target the node
     * @param newSuccessor the new successor node
     * @param mutationContext graph mutation state owned by this translation
     */
    public static void insertBefore(AstNode target, AstNode newSuccessor, GraphMutationContext mutationContext) {
        Node entry = getEntry(target);
        List<AstNode> exits = normalExits(target);
        // Detach the node from its current location
        detachSubtree(target, entry, exits, mutationContext);

        Node successorEntry = getEntry(newSuccessor);
        // Detach the incoming connections to `newSuccessor`
        List<DetachedEdge> incoming = disconnectPredecessors(newSuccessor, successorEntry, mutationContext);
        // Insert the entry into those previously detached connections
        connectInsertion(entry, exits, incoming, successorEntry, mutationContext);
    }

    /**
     * Inserts the given {@link Node} after the given newPredecessor {@link Node} in the EOG graph.
     * @param target the node
     * @param newPredecessor the new predecessor node
     * @param mutationContext graph mutation state owned by this translation
     */
    public static void insertAfter(AstNode target, AstNode newPredecessor, GraphMutationContext mutationContext) {
        Node successor = getCommonSuccessor(newPredecessor, mutationContext);
        Node entry = getEntry(target);
        if (successor == entry) {
            return;
        }
        List<AstNode> exits = normalExits(target);

        // Detach the node from its current location
        detachSubtree(target, entry, exits, mutationContext);

        // Detach the outgoing connections to `newPredecessor`
        List<DetachedEdge> outgoing = disconnectSuccessors(newPredecessor, normalExits(newPredecessor), mutationContext);
        // Insert the entry into those previously detached connections
        connectInsertion(entry, exits, outgoing, successor, mutationContext);
    }

    private static void detachSubtree(AstNode target, Node entry, Collection<? extends Node> exits, GraphMutationContext mutationContext) {
        disconnectPredecessors(target, entry, mutationContext);
        disconnectSuccessors(target, exits, mutationContext);
    }

    /**
     * Connects the inserted subtree at the detached boundary and clears temporary connections.
     * @param entry the subtree entry
     * @param exits the subtree's normal exits
     * @param boundary the detached insertion boundary
     * @param successor the following node, or {@code null}
     * @param mutationContext graph mutation state owned by this translation
     */
    private static void connectInsertion(Node entry, List<? extends Node> exits, List<DetachedEdge> boundary, Node successor,
            GraphMutationContext mutationContext) {
        for (DetachedEdge detached : boundary) {
            // Reuse the outgoing edge so a caller that saved the original boundary can follow the exact connection.
            EvaluationOrder connection = detached.outgoing();
            removeEogEdge(connection);
            connection.setEnd(entry);
            connectEogEdge(connection, mutationContext);
        }

        if (successor != null) {
            for (Node exit : exits) {
                connectEogEdge(new EvaluationOrder(exit, successor, false, null), mutationContext);
            }
        }

        for (DetachedEdge edge : boundary) {
            edge.clear(mutationContext);
        }

        clearDummyNeighbors(entry, mutationContext);
        for (Node exit : exits) {
            clearDummyNeighbors(exit, mutationContext);
        }
    }

    private static void connectEogEdge(EvaluationOrder edge, GraphMutationContext mutationContext) {
        Node start = edge.getStart();
        if (start == mutationContext.getDummyNeighbor() || start instanceof Throw) {
            return;
        }

        attachEogEdge(edge, EOG_APPEND, EOG_APPEND);
    }

    private static EvaluationOrder copyEogEdge(EvaluationOrder edge) {
        var copy = new EvaluationOrder(edge.getStart(), edge.getEnd(), edge.getUnreachable(), edge.getBranch());
        copy.setIndex(edge.getIndex());
        copy.setName(edge.getName());
        copy.setScc(edge.getScc());
        copy.setLoopBackEdge(edge.isLoopBackEdge());
        copy.setLabels(edge.getLabels());
        copy.getAssumptions().addAll(edge.getAssumptions());
        return copy;
    }

    private static void attachEogEdge(EvaluationOrder edge, int outgoingPosition, int incomingPosition) {
        var outgoing = edge.getStart().getNextEOGEdges();
        var incoming = edge.getEnd().getPrevEOGEdges();
        Set<Integer> usedIndices = new HashSet<>();
        outgoing.forEach(existing -> usedIndices.add(existing.getIndex()));
        incoming.forEach(existing -> usedIndices.add(existing.getIndex()));

        // The mirror compares edges before any indexed insertion could repair a colliding index.
        Integer index = edge.getIndex();
        if (index == null || usedIndices.contains(index)) {
            index = outgoing.size();
            while (usedIndices.contains(index)) {
                index++;
            }
        }
        edge.setIndex(index);
        outgoing.add(edge);
        restoreEogPosition(outgoing, edge, outgoingPosition);
        restoreEogPosition(incoming, edge, incomingPosition);
    }

    private static void restoreEogPosition(List<EvaluationOrder> edges, EvaluationOrder appended, int position) {
        if (position == EOG_APPEND || position == edges.size() - 1) {
            return;
        }

        // Reorder only the already attached objects; neither list slots nor edge indices encode the other side's order.
        var rank = new IdentityHashMap<EvaluationOrder, Integer>();
        for (int i = 0; i < edges.size() - 1; i++) {
            rank.put(edges.get(i), i < position ? i : i + 1);
        }
        rank.put(appended, position);
        edges.sort(Comparator.comparingInt(rank::get));
    }

    private static int identityPosition(List<EvaluationOrder> edges, EvaluationOrder edge) {
        for (int i = 0; i < edges.size(); i++) {
            if (edges.get(i) == edge) {
                return i;
            }
        }
        return EOG_APPEND;
    }

    /**
     * Removes the same edge from both endpoints, leaving parallel edges intact. An already detached edge is ignored.
     * @param edge the edge to disconnect
     * @throws TransformationException if the edge is attached on only one side or an equal edge makes mirrored removal
     * ambiguous
     */
    public static void removeEogEdge(EvaluationOrder edge) {
        var outgoing = edge.getStart().getNextEOGEdges();
        var incoming = edge.getEnd().getPrevEOGEdges();
        int outgoingPosition = identityPosition(outgoing, edge);
        int incomingPosition = identityPosition(incoming, edge);
        if (outgoingPosition == EOG_APPEND && incomingPosition == EOG_APPEND) {
            return;
        }

        // The reciprocal callbacks remove by equality and can otherwise erase an unrelated parallel edge.
        if (outgoingPosition == EOG_APPEND || incomingPosition == EOG_APPEND || outgoing.indexOf(edge) != outgoingPosition
                || outgoing.lastIndexOf(edge) != outgoingPosition || incoming.indexOf(edge) != incomingPosition
                || incoming.lastIndexOf(edge) != incomingPosition) {
            throw new TransformationException("Cannot detach an EOG edge without unique reciprocal membership");
        }
        outgoing.remove(outgoingPosition);
    }

    /**
     * Gets the common successor of the given {@link Node} if it has one.
     * <p>
     * When all outgoing exit edges go to the same node, that node is their common successor.
     * @param predecessor the subtree whose outgoing EOG edges are examined
     * @param mutationContext graph mutation state owned by this translation
     * @return the common successor, or {@code null} if there are no outgoing edges after filtering
     * @throws TransformationException if the outgoing edges lead to distinct successor nodes
     */
    static Node getCommonSuccessor(AstNode predecessor, GraphMutationContext mutationContext) {
        List<EvaluationOrder> successors = getExitEdges(predecessor, normalExits(predecessor)).stream()
                .filter(edge -> edge.getEnd() != mutationContext.getDummyNeighbor()).toList();
        if (successors.isEmpty()) {
            return null;
        }
        Node successor = successors.getFirst().getEnd();
        // Merging distinct successors through one inserted subtree would lose their branch association.
        //
        // Consider the following evaluation order graph:
        //
        // beta -true--> X
        // beta -false-> Y
        //
        // There are two possible destinations depending on what the result was.
        //
        // Now suppose we want to insert a node after beta while preserving both branch destinations.
        //
        // beta -> extra -> ?
        //
        // It is not obvious how to do this, for example one could connect them like this:
        //
        // beta -true--
        // |
        // |-> extra -> X or Y?
        // |
        // beta -false-
        //
        // When connecting extra to both X or Y, one would introduce paths that were not present before.
        //
        // Another solution may be to duplicate extra like this:
        //
        // beta -true--> extra -> X
        // beta -false-> extra -> Y
        //
        // This would result in the correct destinations, but duplicating extra becomes an issue.
        // The node may be the root of a subtree;
        // - one would have to clone the entire tree, not only the root
        // - adjust references (the subtree may introduce a variable which can have references)
        // - represent both copies in the AST
        // - track provenance and source locations correctly
        //
        // This is technically feasible, but a more involved effort. At the time of writing this,
        // there seem to be no normalizations that require this.
        //
        // Therefore, this case is explicitly rejected. This ensures that with new normalizations that may
        // require this, one can revisit this topic and introduce a solution.
        if (successors.stream().anyMatch(edge -> edge.getEnd() != successor)) {
            throw new TransformationException("Insertion after distinct EOG successors requires an explicit exit mapping");
        }

        return successor;
    }

    /**
     * Returns true if the {@code maybeSuccessor} {@link Node} is the AST neighbor following the {@code element} node.
     * @param element a {@link Node} object
     * @param maybeSuccessor the potential successor {@link Node}
     * @return true if {@code maybeSuccessor} is an AST successor of {@code element}
     */
    public static boolean isAstSuccessor(AstNode element, AstNode maybeSuccessor) {
        // If maybeSuccessor is the AST successor of element, then an exit edge of element points to maybeSuccessor
        // The exit is likely to be a child node, not element itself
        List<AstNode> exits = getEogBorders(element).getExits();
        Node entry = getEntry(maybeSuccessor);

        return getEntryEdges(maybeSuccessor, entry).stream().map(EvaluationOrder::getStart)
                .anyMatch(start -> exits.stream().anyMatch(exit -> exit == start));
    }

    /**
     * Returns true if the {@code maybeSuccessor} {@link Node} is the EOG successor of the {@code exit} node.
     * @param exit a {@link Node} object
     * @param maybeSuccessor the potential successor {@link Node}
     * @return true if {@code maybeSuccessor} is the EOG successor of {@code exit}
     */
    public static boolean isEogSuccessor(Node exit, Node maybeSuccessor) {
        // After detachment, an EOG half can end at the dummy, which has no AST subtree.
        if (!(maybeSuccessor instanceof AstNode astSuccessor)) {
            List<Node> subtree = List.of(maybeSuccessor);
            boolean hasExternalEntry = maybeSuccessor.getPrevEOG().stream().anyMatch(predecessor -> !subtree.contains(predecessor));
            Node entry = hasExternalEntry ? maybeSuccessor : worklist(subtree, Node::getPrevEOG).getFirst();
            return entry.getPrevEOGEdges().stream().anyMatch(edge -> exit == edge.getStart() && !subtree.contains(edge.getStart()));
        }

        // Unlike isAstSuccessor, we check for edges from exit directly
        Node entry = getEntry(astSuccessor);
        List<EvaluationOrder> entryEdges = getEntryEdges(astSuccessor, entry);

        return entryEdges.stream().anyMatch(e -> exit == e.getStart());
    }

    /**
     * Computes the iterative successors of a list of elements w.r.t. a successor function, collecting those elements with
     * no successors.
     * @param initialList the initial list of elements
     * @param successorFunction the successor function
     * @param <T> the element type
     * @return the list of successors with no successors
     */
    private static <T> List<T> worklist(Collection<T> initialList, Function<T, ? extends List<T>> successorFunction) {
        // Distinct nodes can be equal, so visited nodes are tracked by identity.
        Set<T> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        seen.addAll(initialList);
        Deque<T> worklist = new ArrayDeque<>(initialList);
        List<T> result = new ArrayList<>();
        while (!worklist.isEmpty()) {
            T element = worklist.removeFirst();
            List<T> successors = successorFunction.apply(element);
            if (successors.isEmpty()) {
                result.add(element);
                continue;
            }

            for (T successor : successors) {
                if (!seen.contains(successor)) {
                    seen.add(successor);
                    worklist.addLast(successor);
                }
            }
        }
        return result;
    }
}
