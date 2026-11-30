package de.jplag.java_cpg.passes

import de.fraunhofer.aisec.cpg.TranslationContext
import de.fraunhofer.aisec.cpg.TranslationResult
import de.fraunhofer.aisec.cpg.passes.TranslationResultPass
import de.fraunhofer.aisec.cpg.passes.configuration.DependsOn
import de.jplag.Token
import de.jplag.java_cpg.token.CpgTokenizer
import de.jplag.java_cpg.transformation.operations.GraphMutationContext
import de.jplag.java_cpg.visitor.NodeOrderStrategy
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import java.nio.file.Path
import java.util.function.UnaryOperator

internal fun TranslationResult.tokenize(mutationContext: GraphMutationContext, originalPath: UnaryOperator<Path>): List<Token> {
    val tokens = ArrayList<Token>()
    val listener = CpgTokenizer(mutationContext, originalPath)
    NodeOrderStrategy().walk(
        this,
        { node -> listener.visit(node).ifPresent(tokens::add) },
        { node -> listener.exit(node).ifPresent(tokens::add) }
    )
    return tokens
}

/**
 * This pass tokenizes the [TranslationResult].
 */
@DependsOn(CpgTransformationPass::class)
class TokenizationPass(ctx: TranslationContext) : TranslationResultPass(ctx) {

    class Configuration(val originalPath: UnaryOperator<Path>, mutationContext: GraphMutationContext) :
        GraphMutationPassConfiguration(mutationContext)

    private val configuration = ctx.config.passConfigurations[TokenizationPass::class] as Configuration
    private var tokenList = emptyList<Token>()

    override fun cleanup() {
        logger.info("Found %d tokens".format(tokenList.size))
    }

    override fun accept(translationResult: TranslationResult) {
        tokenList = translationResult.tokenize(configuration.mutationContext, configuration.originalPath)
        translationResult.scratch["tokenList"] = tokenList
    }

    companion object {
        val logger: Logger = LoggerFactory.getLogger(TokenizationPass::class.java)
    }
}
