package de.jplag.java_cpg.passes

import de.fraunhofer.aisec.cpg.TranslationContext
import de.fraunhofer.aisec.cpg.graph.AstNode
import de.fraunhofer.aisec.cpg.graph.declarations.TranslationUnit
import de.fraunhofer.aisec.cpg.helpers.SubgraphWalker
import de.fraunhofer.aisec.cpg.passes.TranslationUnitPass
import de.fraunhofer.aisec.cpg.processing.strategy.Strategy
import java.util.*

/**
 * A pass that prints all found nodes to the console.
 */
class PrintPass(ctx: TranslationContext) : TranslationUnitPass(ctx) {


    override fun accept(translationUnitDeclaration: TranslationUnit) {
        val graphWalker = SubgraphWalker.IterativeGraphWalker(Strategy::AST_FORWARD)
        graphWalker.registerOnNodeVisit { node: AstNode, _ ->
            var code = node.code
            if (Objects.isNull(code)) {
                code = "~no code~"
            } else if (code!!.length > 20) {
                code = code.take(20) + "..."
            }
            System.out.printf("%s[%s]%n", node.javaClass, code)
        }
        for (node in translationUnitDeclaration.astChildren) {
            graphWalker.iterate(node)
        }
    }

    override fun cleanup() {
        // Nothing to do
    }
}
