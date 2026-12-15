package de.jplag.java_cpg.token;

import static de.jplag.java_cpg.token.CpgTokenType.ASSERT_STATEMENT;
import static de.jplag.java_cpg.token.CpgTokenType.ASSIGNMENT;
import static de.jplag.java_cpg.token.CpgTokenType.BREAK;
import static de.jplag.java_cpg.token.CpgTokenType.CASE_STATEMENT;
import static de.jplag.java_cpg.token.CpgTokenType.CATCH_CLAUSE_BEGIN;
import static de.jplag.java_cpg.token.CpgTokenType.CATCH_CLAUSE_END;
import static de.jplag.java_cpg.token.CpgTokenType.CONSTRUCTOR_CALL;
import static de.jplag.java_cpg.token.CpgTokenType.CONTINUE;
import static de.jplag.java_cpg.token.CpgTokenType.DEFAULT_STATEMENT;
import static de.jplag.java_cpg.token.CpgTokenType.DO_WHILE_BLOCK_END;
import static de.jplag.java_cpg.token.CpgTokenType.DO_WHILE_BLOCK_START;
import static de.jplag.java_cpg.token.CpgTokenType.DO_WHILE_STATEMENT;
import static de.jplag.java_cpg.token.CpgTokenType.ELSE_BLOCK_BEGIN;
import static de.jplag.java_cpg.token.CpgTokenType.ELSE_BLOCK_END;
import static de.jplag.java_cpg.token.CpgTokenType.ENUM_DECL_BEGIN;
import static de.jplag.java_cpg.token.CpgTokenType.ENUM_DECL_END;
import static de.jplag.java_cpg.token.CpgTokenType.ENUM_ELEMENT;
import static de.jplag.java_cpg.token.CpgTokenType.FIELD_DECL;
import static de.jplag.java_cpg.token.CpgTokenType.FINALLY_CLAUSE_BEGIN;
import static de.jplag.java_cpg.token.CpgTokenType.FINALLY_CLAUSE_END;
import static de.jplag.java_cpg.token.CpgTokenType.FOR_BLOCK_BEGIN;
import static de.jplag.java_cpg.token.CpgTokenType.FOR_BLOCK_END;
import static de.jplag.java_cpg.token.CpgTokenType.FOR_STATEMENT;
import static de.jplag.java_cpg.token.CpgTokenType.GOTO_STATEMENT;
import static de.jplag.java_cpg.token.CpgTokenType.IF_BLOCK_BEGIN;
import static de.jplag.java_cpg.token.CpgTokenType.IF_BLOCK_END;
import static de.jplag.java_cpg.token.CpgTokenType.IF_STATEMENT;
import static de.jplag.java_cpg.token.CpgTokenType.INCLUDE;
import static de.jplag.java_cpg.token.CpgTokenType.LAMBDA_EXPRESSION;
import static de.jplag.java_cpg.token.CpgTokenType.METHOD_BODY_BEGIN;
import static de.jplag.java_cpg.token.CpgTokenType.METHOD_BODY_END;
import static de.jplag.java_cpg.token.CpgTokenType.METHOD_CALL;
import static de.jplag.java_cpg.token.CpgTokenType.METHOD_DECL_BEGIN;
import static de.jplag.java_cpg.token.CpgTokenType.METHOD_PARAM;
import static de.jplag.java_cpg.token.CpgTokenType.NEW_ARRAY;
import static de.jplag.java_cpg.token.CpgTokenType.RECORD_DECL_BEGIN;
import static de.jplag.java_cpg.token.CpgTokenType.RECORD_DECL_END;
import static de.jplag.java_cpg.token.CpgTokenType.RETURN;
import static de.jplag.java_cpg.token.CpgTokenType.SWITCH_BLOCK_END;
import static de.jplag.java_cpg.token.CpgTokenType.SWITCH_BLOCK_START;
import static de.jplag.java_cpg.token.CpgTokenType.SWITCH_STATEMENT;
import static de.jplag.java_cpg.token.CpgTokenType.SYNCHRONIZED_BLOCK_END;
import static de.jplag.java_cpg.token.CpgTokenType.SYNCHRONIZED_BLOCK_START;
import static de.jplag.java_cpg.token.CpgTokenType.SYNCHRONIZED_STATEMENT;
import static de.jplag.java_cpg.token.CpgTokenType.THROW;
import static de.jplag.java_cpg.token.CpgTokenType.TRY_BLOCK_END;
import static de.jplag.java_cpg.token.CpgTokenType.TRY_BLOCK_START;
import static de.jplag.java_cpg.token.CpgTokenType.TRY_STATEMENT;
import static de.jplag.java_cpg.token.CpgTokenType.VARIABLE_DECL;
import static de.jplag.java_cpg.token.CpgTokenType.WHILE_BLOCK_END;
import static de.jplag.java_cpg.token.CpgTokenType.WHILE_BLOCK_START;
import static de.jplag.java_cpg.token.CpgTokenType.WHILE_STATEMENT;

import java.nio.file.Path;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

import de.fraunhofer.aisec.cpg.graph.AstNode;
import de.fraunhofer.aisec.cpg.graph.declarations.EnumConstant;
import de.fraunhofer.aisec.cpg.graph.declarations.Enumeration;
import de.fraunhofer.aisec.cpg.graph.declarations.Field;
import de.fraunhofer.aisec.cpg.graph.declarations.Import;
import de.fraunhofer.aisec.cpg.graph.declarations.Method;
import de.fraunhofer.aisec.cpg.graph.declarations.Parameter;
import de.fraunhofer.aisec.cpg.graph.declarations.Record;
import de.fraunhofer.aisec.cpg.graph.declarations.TranslationUnit;
import de.fraunhofer.aisec.cpg.graph.declarations.Variable;
import de.fraunhofer.aisec.cpg.graph.expressions.ArrayConstruction;
import de.fraunhofer.aisec.cpg.graph.expressions.Assert;
import de.fraunhofer.aisec.cpg.graph.expressions.Assign;
import de.fraunhofer.aisec.cpg.graph.expressions.Block;
import de.fraunhofer.aisec.cpg.graph.expressions.Break;
import de.fraunhofer.aisec.cpg.graph.expressions.Call;
import de.fraunhofer.aisec.cpg.graph.expressions.Case;
import de.fraunhofer.aisec.cpg.graph.expressions.CatchClause;
import de.fraunhofer.aisec.cpg.graph.expressions.Construction;
import de.fraunhofer.aisec.cpg.graph.expressions.Continue;
import de.fraunhofer.aisec.cpg.graph.expressions.Default;
import de.fraunhofer.aisec.cpg.graph.expressions.DoWhile;
import de.fraunhofer.aisec.cpg.graph.expressions.Expression;
import de.fraunhofer.aisec.cpg.graph.expressions.For;
import de.fraunhofer.aisec.cpg.graph.expressions.ForEach;
import de.fraunhofer.aisec.cpg.graph.expressions.Goto;
import de.fraunhofer.aisec.cpg.graph.expressions.IfElse;
import de.fraunhofer.aisec.cpg.graph.expressions.Lambda;
import de.fraunhofer.aisec.cpg.graph.expressions.Return;
import de.fraunhofer.aisec.cpg.graph.expressions.Switch;
import de.fraunhofer.aisec.cpg.graph.expressions.Synchronized;
import de.fraunhofer.aisec.cpg.graph.expressions.Throw;
import de.fraunhofer.aisec.cpg.graph.expressions.Try;
import de.fraunhofer.aisec.cpg.graph.expressions.While;
import de.jplag.TokenType;
import de.jplag.java_cpg.transformation.operations.GraphMutationContext;

/**
 * This class translates {@link AstNode}s into {@link CpgToken}s.
 */
public class CpgTokenizer {
    private final Function<Path, Path> originalPath;
    private final TokenIdentityTracker tokenIdentities;
    private final Map<Block, BlockKind> blockKinds;

    /**
     * Creates a new {@link CpgTokenizer}.
     * @param mutationContext the mutation context of the current graph transformation
     */
    public CpgTokenizer(GraphMutationContext mutationContext) {
        this(mutationContext, Function.identity());
    }

    /**
     * Creates a tokenizer that maps CPG locations to the input source paths.
     * @param mutationContext the mutation context of the current graph transformation
     * @param originalPath resolves paths reported by CPG
     */
    public CpgTokenizer(GraphMutationContext mutationContext, Function<Path, Path> originalPath) {
        this.originalPath = originalPath;
        this.tokenIdentities = mutationContext.getTokenIdentities();
        this.blockKinds = new IdentityHashMap<>();
    }

    private void registerBlock(Expression statement, BlockKind kind) {
        if (statement instanceof Block block) {
            blockKinds.put(block, kind);
        }
    }

    /**
     * Handles a node visit and registers markers for its structural blocks.
     * @param node the visited node
     * @return the token for this visit, if the node produces one
     */
    public Optional<CpgToken> visit(AstNode node) {
        CpgTokenType type = switch (node) {
            case EnumConstant _ -> ENUM_ELEMENT;
            case Enumeration _ -> ENUM_DECL_BEGIN;
            case Field _ -> FIELD_DECL;
            case Import _ -> INCLUDE;
            case Method methodDeclaration -> {
                registerBlock(methodDeclaration.getBody(), BlockKind.METHOD_BODY);
                yield METHOD_DECL_BEGIN;
            }
            case ArrayConstruction _ -> NEW_ARRAY;
            case Parameter _ -> METHOD_PARAM;
            case Record _ -> RECORD_DECL_BEGIN;
            case Variable _ -> VARIABLE_DECL;
            case Assert _ -> ASSERT_STATEMENT;
            case Break _ -> BREAK;
            case Default _ -> DEFAULT_STATEMENT;
            case Case _ -> CASE_STATEMENT;
            case CatchClause _ -> CATCH_CLAUSE_BEGIN;
            case Continue _ -> CONTINUE;
            case DoWhile doStatement -> {
                registerBlock(doStatement.getStatement(), BlockKind.DO_WHILE_BODY);
                yield DO_WHILE_STATEMENT;
            }
            case ForEach forEachStatement -> {
                registerBlock(forEachStatement.getStatement(), BlockKind.FOR_BODY);
                yield FOR_STATEMENT;
            }
            case For forStatement -> {
                registerBlock(forStatement.getStatement(), BlockKind.FOR_BODY);
                yield FOR_STATEMENT;
            }
            case Goto _ -> GOTO_STATEMENT;
            case IfElse ifStatement -> {
                registerBlock(ifStatement.getThenStatement(), BlockKind.IF_THEN);
                registerBlock(ifStatement.getElseStatement(), BlockKind.IF_ELSE);
                yield IF_STATEMENT;
            }
            case Lambda _ -> LAMBDA_EXPRESSION;
            // implicit return without return value
            case Return returnStatement when returnStatement.getLocation() != null -> RETURN;
            case Switch switchStatement -> {
                registerBlock(switchStatement.getStatement(), BlockKind.SWITCH_BODY);
                yield SWITCH_STATEMENT;
            }
            case Synchronized synchronizedStatement -> {
                registerBlock(synchronizedStatement.getBlock(), BlockKind.SYNCHRONIZED_BODY);
                yield SYNCHRONIZED_STATEMENT;
            }
            case Try tryStatement -> {
                registerBlock(tryStatement.getTryBlock(), BlockKind.TRY_BODY);
                registerBlock(tryStatement.getFinallyBlock(), BlockKind.FINALLY_BODY);
                yield TRY_STATEMENT;
            }
            case Throw _ -> THROW;
            case While whileStatement -> {
                registerBlock(whileStatement.getStatement(), BlockKind.WHILE_BODY);
                yield WHILE_STATEMENT;
            }
            case Assign _ -> ASSIGNMENT;
            case Block block -> {
                var kind = blockKinds.get(block);
                yield kind == null ? null : kind.opening;
            }
            case Construction _ -> CONSTRUCTOR_CALL;
            case Call _ -> METHOD_CALL;
            default -> null;
        };

        return createToken(type, node, false);
    }

    /**
     * Handles a node exit and releases its structural block markers.
     * @param node the exited node
     * @return the token for this exit, if the node produces one
     */
    public Optional<CpgToken> exit(AstNode node) {
        if (node instanceof TranslationUnit translationUnitDeclaration) {
            return Optional.of(CpgToken.fileEnd(translationUnitDeclaration, originalPath));
        }

        CpgTokenType type = switch (node) {
            case Enumeration _ -> ENUM_DECL_END;
            case Record _ -> RECORD_DECL_END;
            case CatchClause _ -> CATCH_CLAUSE_END;
            case Block block -> {
                var kind = blockKinds.remove(block);
                yield kind == null ? null : kind.closing;
            }
            default -> null;
        };

        return createToken(type, node, true);
    }

    /**
     * Identifies the lambda subtree that represents a Java method reference so it can be skipped during tokenization.
     * @param node the candidate subtree root
     * @return whether the lambda and its body share one source location
     */
    public static boolean isSynthesizedMethodReference(AstNode node) {
        if (!(node instanceof Lambda lambda) || lambda.getLocation() == null || lambda.getFunction() == null) {
            return false;
        }

        // The CPG 11.0.6 Java frontend gives every synthesized node the reference's span. An explicit lambda's body starts
        // after its arrow.
        var body = lambda.getFunction().getBody();
        return body != null && lambda.getLocation().equals(body.getLocation());
    }

    private Optional<CpgToken> createToken(TokenType type, AstNode node, boolean isEndToken) {
        if (type == null) {
            return Optional.empty();
        }

        return CpgToken.fromNode(type, node, isEndToken, tokenIdentities.get(node, isEndToken).orElse(null), originalPath);
    }

    private enum BlockKind {
        METHOD_BODY(METHOD_BODY_BEGIN, METHOD_BODY_END),
        FOR_BODY(FOR_BLOCK_BEGIN, FOR_BLOCK_END),
        DO_WHILE_BODY(DO_WHILE_BLOCK_START, DO_WHILE_BLOCK_END),
        IF_THEN(IF_BLOCK_BEGIN, IF_BLOCK_END),
        IF_ELSE(ELSE_BLOCK_BEGIN, ELSE_BLOCK_END),
        WHILE_BODY(WHILE_BLOCK_START, WHILE_BLOCK_END),
        TRY_BODY(TRY_BLOCK_START, TRY_BLOCK_END),
        SWITCH_BODY(SWITCH_BLOCK_START, SWITCH_BLOCK_END),
        SYNCHRONIZED_BODY(SYNCHRONIZED_BLOCK_START, SYNCHRONIZED_BLOCK_END),
        FINALLY_BODY(FINALLY_CLAUSE_BEGIN, FINALLY_CLAUSE_END);

        private final CpgTokenType opening;
        private final CpgTokenType closing;

        BlockKind(CpgTokenType opening, CpgTokenType closing) {
            this.opening = opening;
            this.closing = closing;
        }
    }
}
