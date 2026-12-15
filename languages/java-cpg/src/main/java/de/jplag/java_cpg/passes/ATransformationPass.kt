package de.jplag.java_cpg.passes

import de.fraunhofer.aisec.cpg.TranslationContext
import de.fraunhofer.aisec.cpg.TranslationResult
import de.fraunhofer.aisec.cpg.passes.TranslationResultPass
import de.jplag.java_cpg.transformation.GraphTransformation
import de.jplag.java_cpg.transformation.GraphTransformation.ExecutionPhase.OBLIGATORY
import de.jplag.java_cpg.transformation.matching.CpgIsomorphismDetector
import de.jplag.java_cpg.transformation.matching.pattern.GraphPattern
import de.jplag.java_cpg.transformation.matching.pattern.Match
import de.jplag.java_cpg.transformation.operations.TransformationUtil
import org.slf4j.Logger
import org.slf4j.LoggerFactory

/**
 * A ATransformationPass is an abstract transformation pass. All transformation passes function the same way, but need
 * to be separate classes to work with the CPG pipeline.
 */
abstract class ATransformationPass(ctx: TranslationContext) : TranslationResultPass(ctx) {

    val logger: Logger = LoggerFactory.getLogger(this::class.java)

    protected val mutationContext
        get() = requireNotNull(passConfig<GraphMutationPassConfiguration>()) {
            "Transformation pass requires translation-owned graph mutation state"
        }.mutationContext

    override fun accept(t: TranslationResult) {
        val detector = CpgIsomorphismDetector()
        val transformations = getPhaseSpecificTransformations()
        val recorder = mutationContext.recorder

        for (transformation: GraphTransformation in transformations) {
            detector.loadGraph(t)

            if (transformation.phase() == OBLIGATORY) {
                instantiate(transformation, detector) {}
                continue
            }

            recorder.beginScope(transformation.name()) { ctx.tokenize(t) }
            instantiate(transformation, detector) { recorder.capture { ctx.tokenize(t) } }
            recorder.endScope()
        }

    }

    abstract fun getPhaseSpecificTransformations(): List<GraphTransformation>

    /**
     * Applies the given transformation to all the matches that the detector can find.
     * @param <T> The concrete node type of the target node/GraphTransformation/Match
     */
    private fun instantiate(transformation: GraphTransformation, detector: CpgIsomorphismDetector, afterApplication: () -> Unit) {
        val sourcePattern: GraphPattern = transformation.sourcePattern()

        var count = 0
        var invalidated: Boolean
        do {
            invalidated = false
            var matches: List<Match> = detector.getMatches(sourcePattern)

            if (transformation.executionOrder() == GraphTransformation.ExecutionOrder.DESCENDING_LOCATION) {
                matches = matches.reversed()
            }

            for (match: Match in matches) {
                // transformations may lead to other matches being invalidated
                if (detector.validateMatch(match, sourcePattern)) {
                    count++
                    transformation.apply(match, ctx, mutationContext)
                    afterApplication()
                } else {
                    invalidated = true
                }
            }
        } while (invalidated)

        logger.info("%s: Found %d matches".format(transformation.name(), count))
    }

    override fun cleanup() {
        val dummy = mutationContext.dummyNeighbor
        dummy.nextEOGEdges.filter { it.end === dummy }.forEach(TransformationUtil::removeEogEdge)

        dummy.nextEOGEdges.map { it.end }
            .filter { node ->
                node.nextEOGEdges.isNotEmpty() && node.nextEOGEdges.all { it.end === dummy }
                        && node.prevEOGEdges.all { it.start === dummy }
            }
            .forEach { node ->
                logger.debug("The node %s got isolated and will likely be removed.".format(node))
                dummy.nextEOGEdges.filter { it.end === node }.forEach(TransformationUtil::removeEogEdge)
                dummy.prevEOGEdges.filter { it.start === node }.forEach(TransformationUtil::removeEogEdge)
            }
    }

}
