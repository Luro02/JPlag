package de.jplag.java_cpg.passes

import de.fraunhofer.aisec.cpg.TranslationContext
import de.fraunhofer.aisec.cpg.TranslationResult
import de.fraunhofer.aisec.cpg.graph.Name
import de.fraunhofer.aisec.cpg.graph.Node
import de.fraunhofer.aisec.cpg.helpers.SubgraphWalker
import de.fraunhofer.aisec.cpg.passes.PassConfiguration
import de.fraunhofer.aisec.cpg.passes.TranslationResultPass
import de.fraunhofer.aisec.cpg.passes.configuration.DependsOn
import de.fraunhofer.aisec.cpg.sarif.Region
import de.jplag.Token
import de.jplag.TokenType
import de.jplag.java_cpg.token.CpgNodeListener
import de.jplag.java_cpg.token.CpgToken
import de.jplag.java_cpg.token.CpgTokenConsumer
import de.jplag.java_cpg.visitor.NodeOrderStrategy
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import java.nio.file.Path
import java.util.ArrayDeque
import java.util.function.UnaryOperator

/**
 * This pass tokenizes the [TranslationResult].
 */
@DependsOn(CpgTransformationPass::class)
class TokenizationPass(ctx: TranslationContext) : TranslationResultPass(ctx) {

    class Configuration(val originalPath: UnaryOperator<Path>) : PassConfiguration()

    private val configuration = ctx.config.passConfigurations[TokenizationPass::class] as Configuration
    private val tokenList = ArrayList<Token>()
    private val consumer: CpgTokenConsumer

    init {
        this.consumer = ConcreteCpgTokenConsumer()
    }

    override fun cleanup() {
        logger.info("Found %d tokens".format(tokenList.size))
    }

    private val strategy = NodeOrderStrategy()

    override fun accept(translationResult: TranslationResult) {
        tokenList.clear()
        val listener = CpgNodeListener(consumer)
        val walker: SubgraphWalker.IterativeGraphWalker = SubgraphWalker.IterativeGraphWalker()
        walker.strategy = { strategy.getIterator(it) }
        val stack = ArrayDeque<Node>()
        walker.registerOnNodeVisit { node, parent ->
            // pop and emit exits until the top of the stack matches the parent
            while (stack.isNotEmpty() && stack.peek() != parent) {
                val exited = stack.pop()
                listener.exit(exited)
            }
            listener.visit(node)
            stack.push(node)
        }
        walker.iterate(translationResult)
        // flush remaining exits after traversal completes
        while (stack.isNotEmpty()) {
            val exited = stack.pop()
            listener.exit(exited)
        }
        translationResult.scratch["tokenList"] = tokenList
    }

    private inner class ConcreteCpgTokenConsumer : CpgTokenConsumer() {
        override fun addToken(
            type: TokenType,
            file: Path,
            region: Region,
            length: Int,
            name: Name
        ) {
            val token = CpgToken(type, configuration.originalPath.apply(file), region, length, name)
            tokenList.add(token)
        }
    }

    companion object {
        val logger: Logger = LoggerFactory.getLogger(TokenizationPass::class.java)
    }
}

