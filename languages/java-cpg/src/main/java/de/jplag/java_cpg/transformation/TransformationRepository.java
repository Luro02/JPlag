package de.jplag.java_cpg.transformation;

import static de.jplag.java_cpg.transformation.GraphTransformation.ExecutionOrder.ASCENDING_LOCATION;
import static de.jplag.java_cpg.transformation.GraphTransformation.ExecutionPhase.AST_TRANSFORM;
import static de.jplag.java_cpg.transformation.GraphTransformation.ExecutionPhase.CPG_TRANSFORM;
import static de.jplag.java_cpg.transformation.GraphTransformation.ExecutionPhase.OBLIGATORY;
import static de.jplag.java_cpg.transformation.StructuralRole.ARGUMENT;
import static de.jplag.java_cpg.transformation.StructuralRole.ASSERT_STATEMENT;
import static de.jplag.java_cpg.transformation.StructuralRole.BODY;
import static de.jplag.java_cpg.transformation.StructuralRole.CLASS_DECLARATION;
import static de.jplag.java_cpg.transformation.StructuralRole.CONDITION;
import static de.jplag.java_cpg.transformation.StructuralRole.CONSTRUCTOR_DECLARATION;
import static de.jplag.java_cpg.transformation.StructuralRole.CONTAINING_FILE;
import static de.jplag.java_cpg.transformation.StructuralRole.CONTAINING_RECORD;
import static de.jplag.java_cpg.transformation.StructuralRole.CONTAINING_STATEMENT;
import static de.jplag.java_cpg.transformation.StructuralRole.DECLARATION;
import static de.jplag.java_cpg.transformation.StructuralRole.DECLARATION_CONTAINER;
import static de.jplag.java_cpg.transformation.StructuralRole.DECLARATION_STATEMENT;
import static de.jplag.java_cpg.transformation.StructuralRole.DEFINING_RECORD;
import static de.jplag.java_cpg.transformation.StructuralRole.DO_STATEMENT;
import static de.jplag.java_cpg.transformation.StructuralRole.ELSE_STATEMENT;
import static de.jplag.java_cpg.transformation.StructuralRole.EMPTY_RECORD;
import static de.jplag.java_cpg.transformation.StructuralRole.FIELD_DECLARATION;
import static de.jplag.java_cpg.transformation.StructuralRole.FIELD_USAGE;
import static de.jplag.java_cpg.transformation.StructuralRole.FIELD_VALUE;
import static de.jplag.java_cpg.transformation.StructuralRole.FOR_EACH_STATEMENT;
import static de.jplag.java_cpg.transformation.StructuralRole.FOR_STATEMENT;
import static de.jplag.java_cpg.transformation.StructuralRole.GETTER_METHOD_REFERENCE;
import static de.jplag.java_cpg.transformation.StructuralRole.IF_STATEMENT;
import static de.jplag.java_cpg.transformation.StructuralRole.INITIALIZATION_STATEMENT;
import static de.jplag.java_cpg.transformation.StructuralRole.INNER_CONDITION;
import static de.jplag.java_cpg.transformation.StructuralRole.ITERATION_STATEMENT;
import static de.jplag.java_cpg.transformation.StructuralRole.MEMBER_CALL;
import static de.jplag.java_cpg.transformation.StructuralRole.METHOD_BLOCK;
import static de.jplag.java_cpg.transformation.StructuralRole.METHOD_DECLARATION;
import static de.jplag.java_cpg.transformation.StructuralRole.METHOD_TYPE;
import static de.jplag.java_cpg.transformation.StructuralRole.OPTIONAL_CLASS;
import static de.jplag.java_cpg.transformation.StructuralRole.OPTIONAL_OBJECT;
import static de.jplag.java_cpg.transformation.StructuralRole.RECORD_DECLARATION;
import static de.jplag.java_cpg.transformation.StructuralRole.RETURN_STATEMENT;
import static de.jplag.java_cpg.transformation.StructuralRole.RETURN_TYPE;
import static de.jplag.java_cpg.transformation.StructuralRole.RETURN_VALUE;
import static de.jplag.java_cpg.transformation.StructuralRole.SCOPE_BLOCK;
import static de.jplag.java_cpg.transformation.StructuralRole.SURROUNDING_BLOCK;
import static de.jplag.java_cpg.transformation.StructuralRole.THEN_STATEMENT;
import static de.jplag.java_cpg.transformation.StructuralRole.THROW_EXCEPTION;
import static de.jplag.java_cpg.transformation.StructuralRole.USING_RECORD;
import static de.jplag.java_cpg.transformation.StructuralRole.VARIABLE_DECLARATION;
import static de.jplag.java_cpg.transformation.StructuralRole.VARIABLE_USAGE;
import static de.jplag.java_cpg.transformation.StructuralRole.VARIABLE_VALUE;
import static de.jplag.java_cpg.transformation.StructuralRole.WHILE_STATEMENT;
import static de.jplag.java_cpg.transformation.StructuralRole.WHILE_STATEMENT_BODY;
import static de.jplag.java_cpg.transformation.matching.edges.Edges.BLOCK__STATEMENTS;
import static de.jplag.java_cpg.transformation.matching.edges.Edges.CALL_EXPRESSION__ARGUMENTS;
import static de.jplag.java_cpg.transformation.matching.edges.Edges.CALL_EXPRESSION__CALLEE;
import static de.jplag.java_cpg.transformation.matching.edges.Edges.CALL_EXPRESSION__INVOKES;
import static de.jplag.java_cpg.transformation.matching.edges.Edges.DECLARATION_STATEMENT__DECLARATIONS;
import static de.jplag.java_cpg.transformation.matching.edges.Edges.DO_STATEMENT__STATEMENT;
import static de.jplag.java_cpg.transformation.matching.edges.Edges.FIELD_DECLARATION__MODIFIERS;
import static de.jplag.java_cpg.transformation.matching.edges.Edges.FIELD_DECLARATION__ONLY_USING_RECORD;
import static de.jplag.java_cpg.transformation.matching.edges.Edges.FIELD_DECLARATION__QUALIFYING_RECORD;
import static de.jplag.java_cpg.transformation.matching.edges.Edges.FOR_EACH_STATEMENT__STATEMENT;
import static de.jplag.java_cpg.transformation.matching.edges.Edges.FOR_STATEMENT__CONDITION;
import static de.jplag.java_cpg.transformation.matching.edges.Edges.FOR_STATEMENT__INITIALIZER_STATEMENT;
import static de.jplag.java_cpg.transformation.matching.edges.Edges.FOR_STATEMENT__ITERATION_STATEMENT;
import static de.jplag.java_cpg.transformation.matching.edges.Edges.FOR_STATEMENT__STATEMENT;
import static de.jplag.java_cpg.transformation.matching.edges.Edges.FUNCTION_TYPE__RETURN_TYPES;
import static de.jplag.java_cpg.transformation.matching.edges.Edges.IF_STATEMENT__CONDITION;
import static de.jplag.java_cpg.transformation.matching.edges.Edges.IF_STATEMENT__ELSE_STATEMENT;
import static de.jplag.java_cpg.transformation.matching.edges.Edges.IF_STATEMENT__THEN_STATEMENT;
import static de.jplag.java_cpg.transformation.matching.edges.Edges.MEMBER_EXPRESSION__BASE;
import static de.jplag.java_cpg.transformation.matching.edges.Edges.METHOD_DECLARATION__BODY;
import static de.jplag.java_cpg.transformation.matching.edges.Edges.METHOD_DECLARATION__LOCAL_NAME;
import static de.jplag.java_cpg.transformation.matching.edges.Edges.METHOD_DECLARATION__RECORD_DECLARATION;
import static de.jplag.java_cpg.transformation.matching.edges.Edges.NAMESPACE_DECLARATION__DECLARATIONS;
import static de.jplag.java_cpg.transformation.matching.edges.Edges.NODE__LOCATION;
import static de.jplag.java_cpg.transformation.matching.edges.Edges.NODE__NAME;
import static de.jplag.java_cpg.transformation.matching.edges.Edges.RECORD_DECLARATION__CONSTRUCTORS;
import static de.jplag.java_cpg.transformation.matching.edges.Edges.RECORD_DECLARATION__DECLARATIONS;
import static de.jplag.java_cpg.transformation.matching.edges.Edges.RECORD_DECLARATION__FIELDS;
import static de.jplag.java_cpg.transformation.matching.edges.Edges.RECORD_DECLARATION__METHODS;
import static de.jplag.java_cpg.transformation.matching.edges.Edges.RECORD_DECLARATION__NAME;
import static de.jplag.java_cpg.transformation.matching.edges.Edges.RECORD_DECLARATION__STATEMENTS;
import static de.jplag.java_cpg.transformation.matching.edges.Edges.REFERENCE__REFERS_TO;
import static de.jplag.java_cpg.transformation.matching.edges.Edges.RETURN_STATEMENT__RETURN_VALUES;
import static de.jplag.java_cpg.transformation.matching.edges.Edges.TRANSLATION_UNIT__DECLARATIONS;
import static de.jplag.java_cpg.transformation.matching.edges.Edges.UNARY_OPERATOR__INPUT;
import static de.jplag.java_cpg.transformation.matching.edges.Edges.UNARY_OPERATOR__OPERATOR_CODE;
import static de.jplag.java_cpg.transformation.matching.edges.Edges.VALUE_DECLARATION__TYPE;
import static de.jplag.java_cpg.transformation.matching.edges.Edges.VALUE_DECLARATION__USAGES;
import static de.jplag.java_cpg.transformation.matching.edges.Edges.VARIABLE_DECLARATION__INITIALIZER;
import static de.jplag.java_cpg.transformation.matching.edges.Edges.VARIABLE_DECLARATION__SCOPE_OWNER;
import static de.jplag.java_cpg.transformation.matching.edges.Edges.WHILE_STATEMENT__CONDITION;
import static de.jplag.java_cpg.transformation.matching.edges.Edges.WHILE_STATEMENT__STATEMENT;
import static de.jplag.java_cpg.transformation.matching.pattern.PatternUtil.allElements;
import static de.jplag.java_cpg.transformation.matching.pattern.PatternUtil.attributeContains;
import static de.jplag.java_cpg.transformation.matching.pattern.PatternUtil.attributeEquals;
import static de.jplag.java_cpg.transformation.matching.pattern.PatternUtil.attributeToStringEquals;
import static de.jplag.java_cpg.transformation.matching.pattern.PatternUtil.attributeToStringStartsWith;
import static de.jplag.java_cpg.transformation.matching.pattern.PatternUtil.isConstant;
import static de.jplag.java_cpg.transformation.matching.pattern.PatternUtil.isFieldReference;
import static de.jplag.java_cpg.transformation.matching.pattern.PatternUtil.nElements;
import static de.jplag.java_cpg.transformation.matching.pattern.PatternUtil.notInstanceOf;
import static de.jplag.java_cpg.transformation.matching.pattern.PatternUtil.notNull;
import static de.jplag.java_cpg.transformation.matching.pattern.PatternUtil.nthElement;
import static de.jplag.java_cpg.transformation.matching.pattern.PatternUtil.or;

import de.fraunhofer.aisec.cpg.graph.AccessValues;
import de.fraunhofer.aisec.cpg.graph.Node;
import de.fraunhofer.aisec.cpg.graph.declarations.Constructor;
import de.fraunhofer.aisec.cpg.graph.declarations.Declaration;
import de.fraunhofer.aisec.cpg.graph.declarations.Enumeration;
import de.fraunhofer.aisec.cpg.graph.declarations.Field;
import de.fraunhofer.aisec.cpg.graph.declarations.Method;
import de.fraunhofer.aisec.cpg.graph.declarations.Namespace;
import de.fraunhofer.aisec.cpg.graph.declarations.Record;
import de.fraunhofer.aisec.cpg.graph.declarations.TranslationUnit;
import de.fraunhofer.aisec.cpg.graph.declarations.Variable;
import de.fraunhofer.aisec.cpg.graph.expressions.Assert;
import de.fraunhofer.aisec.cpg.graph.expressions.Block;
import de.fraunhofer.aisec.cpg.graph.expressions.DeclarationStatement;
import de.fraunhofer.aisec.cpg.graph.expressions.DoWhile;
import de.fraunhofer.aisec.cpg.graph.expressions.Empty;
import de.fraunhofer.aisec.cpg.graph.expressions.Expression;
import de.fraunhofer.aisec.cpg.graph.expressions.For;
import de.fraunhofer.aisec.cpg.graph.expressions.ForEach;
import de.fraunhofer.aisec.cpg.graph.expressions.IfElse;
import de.fraunhofer.aisec.cpg.graph.expressions.MemberAccess;
import de.fraunhofer.aisec.cpg.graph.expressions.MemberCall;
import de.fraunhofer.aisec.cpg.graph.expressions.Reference;
import de.fraunhofer.aisec.cpg.graph.expressions.Return;
import de.fraunhofer.aisec.cpg.graph.expressions.Throw;
import de.fraunhofer.aisec.cpg.graph.expressions.Try;
import de.fraunhofer.aisec.cpg.graph.expressions.UnaryOperator;
import de.fraunhofer.aisec.cpg.graph.expressions.While;
import de.fraunhofer.aisec.cpg.graph.types.FunctionType;
import de.fraunhofer.aisec.cpg.graph.types.ObjectType;
import de.jplag.java_cpg.transformation.matching.edges.CpgEdge;
import de.jplag.java_cpg.transformation.matching.edges.EdgeUtil;
import de.jplag.java_cpg.transformation.matching.pattern.GraphPatternBuilder;
import de.jplag.java_cpg.transformation.matching.pattern.MultiGraphPattern;
import de.jplag.java_cpg.transformation.matching.pattern.PatternUtil;
import de.jplag.java_cpg.transformation.matching.pattern.SimpleGraphPattern;

/**
 * Contains factory methods to create different {@link GraphTransformation}s.
 */
public class TransformationRepository {
    /*
     * These constants are supposed to avoid uselessly building the same graph transformations multiple times.
     * Alternatively, all factory methods could be public and use private fields to create a kind-of singleton pattern.
     */
    /**
     * Constant <code>ifWithNegatedConditionResolution</code>..
     */
    public static final GraphTransformation ifWithNegatedConditionResolution = ifWithNegatedConditionResolution();
    /**
     * Constant <code>forStatementToWhileStatement</code>.
     */
    public static final GraphTransformation forStatementToWhileStatement = forStatementToWhileStatement();
    /**
     * Constant {@code removeAssertion}.
     */
    public static final GraphTransformation removeAssertion = removeAssertion();
    /**
     * Constant <code>removeGetterMethod</code>.
     */
    public static final GraphTransformation removeGetterMethod = removeGetterMethod();
    /**
     * Constant <code>removeUnusedVariableDeclaration</code>.
     */
    public static final GraphTransformation removeUnusedVariableDeclaration = removeUnusedVariableDeclaration();

    /**
     * Constant <code>removeEmptyDeclarationStatement</code>.
     */
    public static final GraphTransformation removeEmptyDeclarationStatement = removeEmptyDeclarationStatement();
    /**
     * Constant <code>removeLibraryRecord</code>.
     */
    public static final GraphTransformation removeLibraryRecord = removeLibraryRecord();
    /**
     * Constant <code>removeLibraryField</code>.
     */
    public static final GraphTransformation removeLibraryField = removeLibraryField();
    /**
     * Constant <code>moveConstantToOnlyUsingClass</code>.
     */
    public static final GraphTransformation moveConstantToOnlyUsingClass = moveConstantToOnlyUsingClass();
    /**
     * Constant <code>inlineSingleUseVariable</code>.
     */
    public static final GraphTransformation inlineSingleUseVariable = inlineSingleUseVariable();

    /**
     * Constant <code>inlineSingleUseConstant</code>.
     */
    public static final GraphTransformation inlineSingleUseConstant = inlineSingleUseConstant();
    /**
     * Constant <code>removeEmptyConstructor</code>.
     */
    public static final GraphTransformation removeEmptyConstructor = removeEmptyConstructor();

    /**
     * Constant <code>removeEmptyRecord</code>.
     */
    public static final GraphTransformation removeEmptyRecord = removeEmptyRecord();
    /**
     * Constant <code>removeImplicitStandardConstructor</code>.
     */
    public static final GraphTransformation removeImplicitStandardConstructor = removeImplicitStandardConstructor();
    /**
     * Constant <code>removeOptionalOfCall</code>.
     */
    public static final GraphTransformation removeOptionalOfCall = removeOptionalOfCall();
    /**
     * Constant <code>removeOptionalGetCall</code>.
     */
    public static final GraphTransformation removeOptionalGetCall = removeOptionalGetCall();
    /**
     * Constant <code>removeUnsupportedConstructor</code>.
     */
    public static final GraphTransformation removeUnsupportedConstructor = removeUnsupportedConstructor();
    /**
     * Constant <code>removeUnsupportedMethod</code>.
     */
    public static final GraphTransformation removeUnsupportedMethod = removeUnsupportedMethod();
    /**
     * Constant <code>wrapElseStatement</code>.
     */
    public static final GraphTransformation wrapElseStatement = wrapElseStatement();
    /**
     * Constant <code>wrapForEachStatement</code>.
     */
    public static final GraphTransformation wrapForEachStatement = wrapForEachStatement();
    /**
     * Constant <code>wrapForStatement</code>.
     */
    public static final GraphTransformation wrapForStatement = wrapForStatement();
    /**
     * Constant <code>wrapThenStatement</code>.
     */
    public static final GraphTransformation wrapThenStatement = wrapThenStatement();
    /**
     * Constant <code>wrapWhileStatement</code>.
     */
    public static final GraphTransformation wrapWhileStatement = wrapWhileStatement();
    /**
     * Constant <code>wrapDoStatement</code>.
     */
    public static final GraphTransformation wrapDoStatement = wrapDoStatement();

    private TransformationRepository() {
    }

    /**
     * Creates a {@link GraphTransformation} that un-negates the condition of an if statement and swaps the then and else
     * blocks.
     * @return the graph transformation object
     */
    private static GraphTransformation ifWithNegatedConditionResolution() {
        SimpleGraphPattern<IfElse> sourcePattern = new GraphPatternBuilder() {
            @Override
            public SimpleGraphPattern<IfElse> build() {
                return create(IfElse.class, IF_STATEMENT,
                        related(IF_STATEMENT__CONDITION, UnaryOperator.class, CONDITION,
                                property(attributeEquals(UNARY_OPERATOR__OPERATOR_CODE, "!")),
                                related(UNARY_OPERATOR__INPUT, Expression.class, INNER_CONDITION)),
                        related(IF_STATEMENT__THEN_STATEMENT, Expression.class, THEN_STATEMENT),
                        related(IF_STATEMENT__ELSE_STATEMENT, Expression.class, ELSE_STATEMENT));
            }
        }.build();

        SimpleGraphPattern<IfElse> targetPattern = new GraphPatternBuilder() {

            @Override
            public SimpleGraphPattern<IfElse> build() {
                return create(IfElse.class, IF_STATEMENT, related(IF_STATEMENT__CONDITION, Expression.class, INNER_CONDITION),
                        related(IF_STATEMENT__THEN_STATEMENT, Expression.class, ELSE_STATEMENT),
                        related(IF_STATEMENT__ELSE_STATEMENT, Expression.class, THEN_STATEMENT));
            }
        }.build();

        return GraphTransformation.Builder.from(sourcePattern, targetPattern, "ifWithNegatedConditionResolution", AST_TRANSFORM)
                .setExecutionOrder(ASCENDING_LOCATION).build();
    }

    /**
     * Creates a transformation that removes entire assertion subtrees before dependency analysis.
     * @return the graph transformation object
     */
    private static GraphTransformation removeAssertion() {
        SimpleGraphPattern<Node> sourcePattern = new GraphPatternBuilder() {
            @Override
            public SimpleGraphPattern<Node> build() {
                return wildcardParent(Assert.class, ASSERT_STATEMENT, setRepresentingNode());
            }
        }.build();
        SimpleGraphPattern<Node> targetPattern = new GraphPatternBuilder() {
            @Override
            public SimpleGraphPattern<Node> build() {
                return emptyWildcardParent();
            }
        }.build();

        return GraphTransformation.Builder.from(sourcePattern, targetPattern, "removeAssertion", AST_TRANSFORM).build();
    }

    /**
     * Creates a {@link GraphTransformation} that replaces a {@link Variable} of an unused variable by an {@link Empty}.
     * @return the graph transformation object
     */
    private static GraphTransformation removeUnusedVariableDeclaration() {
        MultiGraphPattern sourcePattern = new GraphPatternBuilder() {
            @Override
            public MultiGraphPattern build() {
                // A try resource is closed implicitly, so it is needed even without explicit reads.
                return multiRoot(wildcardParent(Variable.class, VARIABLE_DECLARATION, setRepresentingNode(),
                        property(nElements(VALUE_DECLARATION__USAGES, 0)), property(notInstanceOf(VARIABLE_DECLARATION__SCOPE_OWNER, Try.class)),
                        related(VARIABLE_DECLARATION__SCOPE_OWNER, Expression.class, CONTAINING_STATEMENT)));
            }
        }.build();
        MultiGraphPattern targetPattern = new GraphPatternBuilder() {
            @Override
            public MultiGraphPattern build() {
                return multiRoot(emptyWildcardParent());
            }
        }.build();

        return GraphTransformation.Builder.from(sourcePattern, targetPattern, "removeUnusedVariableDeclarations", CPG_TRANSFORM).build();
    }

    /**
     * Creates a {@link GraphTransformation} that removes a {@link DeclarationStatement} with no {@link Declaration}s.
     * @return the graph transformation object
     */
    private static GraphTransformation removeEmptyDeclarationStatement() {
        SimpleGraphPattern<Node> sourcePattern = new GraphPatternBuilder() {
            @Override
            public SimpleGraphPattern<Node> build() {
                return wildcardParent(DeclarationStatement.class, DECLARATION_STATEMENT, setRepresentingNode(),
                        property(PatternUtil.nElements(DECLARATION_STATEMENT__DECLARATIONS, 0)));
            }
        }.build();
        SimpleGraphPattern<Node> targetPattern = new GraphPatternBuilder() {
            @Override
            public SimpleGraphPattern<Node> build() {
                return emptyWildcardParent();
            }
        }.build();

        return GraphTransformation.Builder.from(sourcePattern, targetPattern, "removeEmptyDeclarationStatement", CPG_TRANSFORM).build();
    }

    /**
     * Creates a {@link GraphTransformation} that replaces {@link For}s by equivalent {@link While}s.
     * @return the graph transformation
     */
    private static GraphTransformation forStatementToWhileStatement() {
        SimpleGraphPattern<Node> sourcePattern = new GraphPatternBuilder() {
            @Override
            public SimpleGraphPattern<Node> build() {
                return wildcardParent(For.class, FOR_STATEMENT, setRepresentingNode(),
                        related(FOR_STATEMENT__INITIALIZER_STATEMENT, Expression.class, INITIALIZATION_STATEMENT),
                        related(FOR_STATEMENT__CONDITION, Expression.class, CONDITION),
                        related(FOR_STATEMENT__ITERATION_STATEMENT, Expression.class, ITERATION_STATEMENT),
                        related(FOR_STATEMENT__STATEMENT, Expression.class, BODY));
            }
        }.build();

        SimpleGraphPattern<Node> targetPattern = new GraphPatternBuilder() {
            @Override
            public SimpleGraphPattern<Node> build() {
                return wildcardParent(Block.class, SURROUNDING_BLOCK,
                        relatedConsecutive(BLOCK__STATEMENTS, Expression.class, node(Expression.class, INITIALIZATION_STATEMENT),
                                node(While.class, WHILE_STATEMENT, related(WHILE_STATEMENT__CONDITION, Expression.class, CONDITION),
                                        related(WHILE_STATEMENT__STATEMENT, Block.class, WHILE_STATEMENT_BODY, relatedConsecutive(BLOCK__STATEMENTS,
                                                Expression.class, node(Expression.class, BODY), node(Expression.class, ITERATION_STATEMENT))))));
            }

        }.build();
        return GraphTransformation.Builder.from(sourcePattern, targetPattern, "forStmtToWhileStmt", AST_TRANSFORM)
                .setSourceLocation(WHILE_STATEMENT, FOR_STATEMENT).setSourceLocation(WHILE_STATEMENT_BODY, BODY)
                .setTokenIdentity(WHILE_STATEMENT, FOR_STATEMENT).setTokenIdentity(WHILE_STATEMENT_BODY, BODY).setExecutionOrder(ASCENDING_LOCATION)
                .build();

    }

    /**
     * Creates a {@link GraphTransformation} that removes fields without a proper location from RecordDeclarations. These
     * are fields of library classes that the CPG is unable to resolve correctly.
     * @return the graph transformation
     */
    private static GraphTransformation removeLibraryField() {
        /*
         * The SymbolResolver pass may interpret references to the standard library (e.g. java.util.List) as fields of the
         * current record. This transformation removes these fields.
         */
        SimpleGraphPattern<Record> sourcePattern = new GraphPatternBuilder() {
            @Override
            public SimpleGraphPattern<Record> build() {
                return create(Record.class, RECORD_DECLARATION, related1ToN(RECORD_DECLARATION__FIELDS, Field.class, FIELD_DECLARATION,
                        setRepresentingNode(), property(attributeEquals(NODE__LOCATION, null))));
            }
        }.build();
        SimpleGraphPattern<Record> targetPattern = new GraphPatternBuilder() {
            @Override
            public SimpleGraphPattern<Record> build() {
                return create(Record.class, RECORD_DECLARATION);
            }
        }.build();

        // SymbolResolver comes after TransformationPass -> Phase 2
        return GraphTransformation.Builder.from(sourcePattern, targetPattern, "removeLibraryFields", CPG_TRANSFORM).build();
    }

    /**
     * Creates a {@link GraphTransformation} that removes records without a proper location from
     * TranslationUnitDeclarations. These are classes from libraries that the CPG is unable to resolve correctly.
     * @return the graph transformation
     */
    private static GraphTransformation removeLibraryRecord() {
        SimpleGraphPattern<TranslationUnit> sourcePattern = new GraphPatternBuilder() {
            @Override
            public SimpleGraphPattern<TranslationUnit> build() {
                return create(TranslationUnit.class, DECLARATION_CONTAINER, related1ToN(TRANSLATION_UNIT__DECLARATIONS, Record.class, DECLARATION,
                        setRepresentingNode(), property(attributeEquals(NODE__LOCATION, null))));
            }
        }.build();
        SimpleGraphPattern<TranslationUnit> targetPattern = new GraphPatternBuilder() {
            @Override
            public SimpleGraphPattern<TranslationUnit> build() {
                return create(TranslationUnit.class, DECLARATION_CONTAINER);
            }
        }.build();

        return GraphTransformation.Builder.from(sourcePattern, targetPattern, "removeLibraryRecords", CPG_TRANSFORM).build();
    }

    /**
     * Moves a static final field to its only using record and requalifies all resolved usages, regardless of how the field
     * was qualified in the original source. This counters the formation of classes used only to hold constants.
     * @return the graph transformation
     */
    private static GraphTransformation moveConstantToOnlyUsingClass() {
        MultiGraphPattern sourcePattern = new GraphPatternBuilder() {
            @Override
            public MultiGraphPattern build() {
                return multiRoot(
                        create(Record.class, DEFINING_RECORD, related1ToN(RECORD_DECLARATION__FIELDS, Field.class, FIELD_DECLARATION,
                                setRepresentingNode(), property(attributeContains(FIELD_DECLARATION__MODIFIERS, "final")),
                                property(attributeContains(FIELD_DECLARATION__MODIFIERS, "static")), property(EdgeUtil::canRequalifyFieldUsages),
                                related(FIELD_DECLARATION__ONLY_USING_RECORD, Record.class, USING_RECORD, notEqualTo(DEFINING_RECORD)),
                                relatedExisting(FIELD_DECLARATION__QUALIFYING_RECORD, Record.class, DEFINING_RECORD))),
                        create(Record.class, USING_RECORD));
            }
        }.build();
        MultiGraphPattern targetPattern = new GraphPatternBuilder() {
            @Override
            public MultiGraphPattern build() {
                return multiRoot(create(Record.class, DEFINING_RECORD), create(Record.class, USING_RECORD, related1ToN(RECORD_DECLARATION__FIELDS,
                        Field.class, FIELD_DECLARATION, relatedExisting(FIELD_DECLARATION__QUALIFYING_RECORD, Record.class, USING_RECORD))));
            }
        }.build();

        return GraphTransformation.Builder.from(sourcePattern, targetPattern, "moveConstantToOnlyUsingClass", CPG_TRANSFORM).build();
    }

    /**
     * Creates a {@link GraphTransformation} that inlines a local variable into its single use. The variable must have
     * exactly one usage, the usage must be a read, and the initializer's value must not change between the declaration and
     * the usage. The usage is replaced by the initializer, and the declaration is removed.
     * <p>
     * This is a normalization heuristic, so it can change when the initializer is evaluated, not only where its value is
     * read. The initializer then runs at the usage instead of at the declaration. If the usage lies in a loop that does not
     * contain the declaration, the initializer runs once per iteration instead of once.
     * @return the graph transformation
     */
    private static GraphTransformation inlineSingleUseVariable() {
        MultiGraphPattern sourcePattern = new GraphPatternBuilder() {
            @Override
            public MultiGraphPattern build() {
                return multiRoot(
                        // parent pointer
                        wildcardParent(Variable.class, VARIABLE_DECLARATION, setRepresentingNode(), property(notNull(NODE__LOCATION)),
                                property(nElements(VALUE_DECLARATION__USAGES, 1)),
                                related(nthElement(VALUE_DECLARATION__USAGES, 0), Reference.class, VARIABLE_USAGE,
                                        property(reference -> reference.getAccess() == AccessValues.READ)),
                                related(VARIABLE_DECLARATION__INITIALIZER, Expression.class, VARIABLE_VALUE,
                                        assignedValueStableBetween(VARIABLE_DECLARATION, VARIABLE_USAGE)),
                                related(VARIABLE_DECLARATION__SCOPE_OWNER, Block.class, SCOPE_BLOCK)),
                        wildcardParent(Reference.class, VARIABLE_USAGE, relatedExisting(REFERENCE__REFERS_TO, Variable.class, VARIABLE_DECLARATION)),
                        wildcardParent(Block.class, SCOPE_BLOCK));
            }
        }.build();

        MultiGraphPattern targetPattern = new GraphPatternBuilder() {
            @Override
            public MultiGraphPattern build() {
                return multiRoot(
                        // remove variable declaration from AST parent
                        emptyWildcardParent(),
                        // replace variable reference by value
                        wildcardParent(Expression.class, VARIABLE_VALUE), wildcardParent(Block.class, SCOPE_BLOCK));
            }
        }.build();

        return GraphTransformation.Builder.from(sourcePattern, targetPattern, "inlineSingleUseVariable", CPG_TRANSFORM)
                .setExecutionOrder(ASCENDING_LOCATION).build();
    }

    /**
     * Creates a {@link GraphTransformation} that, for a constant that is only referenced once, replaces that reference by
     * the value of the variable.
     * @return the graph transformation
     */
    private static GraphTransformation inlineSingleUseConstant() {
        MultiGraphPattern sourcePattern = new GraphPatternBuilder() {
            @Override
            public MultiGraphPattern build() {
                return multiRoot(
                        // parent pointer
                        create(Record.class, CONTAINING_RECORD,
                                related1ToN(RECORD_DECLARATION__FIELDS, Field.class, FIELD_DECLARATION, setRepresentingNode(),
                                        property(notNull(NODE__LOCATION)), property(attributeContains(FIELD_DECLARATION__MODIFIERS, "final")),
                                        property(attributeContains(FIELD_DECLARATION__MODIFIERS, "static")),
                                        property(nElements(VALUE_DECLARATION__USAGES, 1)),
                                        related(nthElement(VALUE_DECLARATION__USAGES, 0), Reference.class, FIELD_USAGE),
                                        related(VARIABLE_DECLARATION__INITIALIZER, Expression.class, FIELD_VALUE))),
                        wildcardParent(Reference.class, FIELD_USAGE, relatedExisting(REFERENCE__REFERS_TO, Field.class, FIELD_DECLARATION)));
            }
        }.build();

        MultiGraphPattern targetPattern = new GraphPatternBuilder() {
            @Override
            public MultiGraphPattern build() {
                return multiRoot(
                        // remove field declaration from class
                        create(Record.class, CONTAINING_RECORD),
                        // replace variable reference by value
                        wildcardParent(Expression.class, FIELD_VALUE));
            }
        }.build();

        return GraphTransformation.Builder.from(sourcePattern, targetPattern, "inlineSingleUseConstant", CPG_TRANSFORM).build();
    }

    /**
     * Creates a {@link GraphTransformation} that removes ConstructorDeclarations without proper locations from records.
     * These are representations of the implicit constructor without parameters inherited from the Object class.
     * @return the graph transformation
     */
    private static GraphTransformation removeImplicitStandardConstructor() {
        SimpleGraphPattern<Record> sourcePattern = new GraphPatternBuilder() {
            @Override
            public SimpleGraphPattern<Record> build() {

                return create(Record.class, DEFINING_RECORD, related1ToN(RECORD_DECLARATION__CONSTRUCTORS, Constructor.class, CONSTRUCTOR_DECLARATION,
                        property(attributeEquals(NODE__LOCATION, null))));
            }
        }.build();

        SimpleGraphPattern<Record> targetPattern = new GraphPatternBuilder() {
            @Override
            public SimpleGraphPattern<Record> build() {
                // remove constructor declaration from record
                return create(Record.class, DEFINING_RECORD);
            }
        }.build();

        // Must run in PHASE_TWO, otherwise any reference to the standard constructor reinserts a Constructor
        return GraphTransformation.Builder.from(sourcePattern, targetPattern, "removeImplicitStandardConstructor", CPG_TRANSFORM).build();
    }

    /**
     * Creates a {@link GraphTransformation} that removes ConstructorDeclarations with an empty body.
     * @return the graph transformation
     */
    private static GraphTransformation removeEmptyConstructor() {
        SimpleGraphPattern<Record> sourcePattern = new GraphPatternBuilder() {
            @Override
            public SimpleGraphPattern<Record> build() {
                return create(Record.class, CONTAINING_RECORD,
                        related1ToN(RECORD_DECLARATION__CONSTRUCTORS, Constructor.class, CONSTRUCTOR_DECLARATION, setRepresentingNode(),
                                stopRecursion(),
                                related(METHOD_DECLARATION__BODY, Block.class, METHOD_BLOCK, property(nElements(BLOCK__STATEMENTS, 1)),
                                        related(nthElement(BLOCK__STATEMENTS, 0), Return.class, RETURN_STATEMENT,
                                                property(attributeEquals(NODE__LOCATION, null))))));

            }
        }.build();

        SimpleGraphPattern<Record> targetPattern = new GraphPatternBuilder() {
            @Override
            public SimpleGraphPattern<Record> build() {
                return create(Record.class, CONTAINING_RECORD);
            }
        }.build();

        return GraphTransformation.Builder.from(sourcePattern, targetPattern, "removeEmptyConstructor", CPG_TRANSFORM).build();
    }

    /**
     * Creates a {@link GraphTransformation} that removes ConstructorDeclarations where the body consists only of a
     * ThrowStatement.
     * @return the graph transformation
     */
    private static GraphTransformation removeUnsupportedConstructor() {
        SimpleGraphPattern<Record> sourcePattern = new GraphPatternBuilder() {
            @Override
            public SimpleGraphPattern<Record> build() {
                return create(Record.class, CONTAINING_RECORD, related1ToN(RECORD_DECLARATION__CONSTRUCTORS, Constructor.class,
                        CONSTRUCTOR_DECLARATION, setRepresentingNode(), stopRecursion(),
                        related(METHOD_DECLARATION__BODY, Block.class, METHOD_BLOCK, property(nElements(BLOCK__STATEMENTS, 2)),
                                related(nthElement(BLOCK__STATEMENTS, 0), Throw.class, THROW_EXCEPTION), related(nthElement(BLOCK__STATEMENTS, 1),
                                        Return.class, RETURN_STATEMENT, property(attributeEquals(NODE__LOCATION, null))))));

            }
        }.build();

        SimpleGraphPattern<Record> targetPattern = new GraphPatternBuilder() {
            @Override
            public SimpleGraphPattern<Record> build() {
                return create(Record.class, CONTAINING_RECORD);
            }
        }.build();

        return GraphTransformation.Builder.from(sourcePattern, targetPattern, "removeUnsupportedConstructor", CPG_TRANSFORM).build();
    }

    /**
     * Creates a {@link GraphTransformation} that removes MethodDeclarations where the body consists only of a
     * ThrowStatement.
     * @return the graph transformation
     */
    private static GraphTransformation removeUnsupportedMethod() {
        SimpleGraphPattern<Record> sourcePattern = new GraphPatternBuilder() {
            @Override
            public SimpleGraphPattern<Record> build() {
                return create(Record.class, CONTAINING_RECORD, related1ToN(RECORD_DECLARATION__METHODS, Method.class, METHOD_DECLARATION,
                        setRepresentingNode(), stopRecursion(),
                        related(METHOD_DECLARATION__BODY, Block.class, METHOD_BLOCK, property(nElements(BLOCK__STATEMENTS, 2)),
                                related(nthElement(BLOCK__STATEMENTS, 0), Throw.class, THROW_EXCEPTION), related(nthElement(BLOCK__STATEMENTS, 1),
                                        Return.class, RETURN_STATEMENT, property(attributeEquals(NODE__LOCATION, null))))));

            }
        }.build();

        SimpleGraphPattern<Record> targetPattern = new GraphPatternBuilder() {
            @Override
            public SimpleGraphPattern<Record> build() {
                return create(Record.class, CONTAINING_RECORD);
            }
        }.build();

        return GraphTransformation.Builder.from(sourcePattern, targetPattern, "removeUnsupportedMethod", CPG_TRANSFORM).build();
    }

    /**
     * Creates a {@link GraphTransformation} that removes record declarations without enum entries, initializer blocks or
     * members written in the source. Members that CPG only inferred do not count.
     * @return the graph transformation
     */
    private static GraphTransformation removeEmptyRecord() {
        SimpleGraphPattern<Namespace> sourcePattern = new GraphPatternBuilder() {
            @Override
            public SimpleGraphPattern<Namespace> build() {
                return create(Namespace.class, CONTAINING_FILE,
                        related1ToN(NAMESPACE_DECLARATION__DECLARATIONS, Record.class, EMPTY_RECORD, setRepresentingNode(),
                                property(nElements(RECORD_DECLARATION__STATEMENTS, 0)),
                                property(allElements(RECORD_DECLARATION__DECLARATIONS, attributeEquals(NODE__LOCATION, null))),
                                property(record -> !(record instanceof Enumeration enumDeclaration) || enumDeclaration.getEntries().isEmpty())));
            }
        }.build();

        SimpleGraphPattern<Namespace> targetPattern = new GraphPatternBuilder() {
            @Override
            public SimpleGraphPattern<Namespace> build() {
                // remove Record from Namespace
                return create(Namespace.class, CONTAINING_FILE);
            }
        }.build();
        return GraphTransformation.Builder.from(sourcePattern, targetPattern, "removeEmptyRecord", CPG_TRANSFORM).build();
    }

    /**
     * Creates a {@link GraphTransformation} that wraps the "then" statement of an {@link IfElse} in a {@link Block} if is
     * not a {@link Block}.
     * @return the graph transformation
     */
    private static GraphTransformation wrapThenStatement() {
        return wrapInBlock(IfElse.class, IF_STATEMENT, IF_STATEMENT__THEN_STATEMENT, "wrapThenStatement");
    }

    /**
     * Creates a {@link GraphTransformation} that wraps the "else" statement of an {@link IfElse} in a {@link Block} if is
     * not a {@link Block}.
     * @return the graph transformation
     */
    private static GraphTransformation wrapElseStatement() {
        return wrapInBlock(IfElse.class, IF_STATEMENT, IF_STATEMENT__ELSE_STATEMENT, "wrapElseStatement");
    }

    /**
     * Wraps a {@link ForEach} body in a {@link Block} so tokenization can emit its boundaries.
     * @return the graph transformation
     */
    private static GraphTransformation wrapForEachStatement() {
        return wrapInBlock(ForEach.class, FOR_EACH_STATEMENT, FOR_EACH_STATEMENT__STATEMENT, "wrapForEachStatement");
    }

    /**
     * Creates a {@link GraphTransformation} that wraps the "do" statement of a {@link For} in a {@link Block} if is not a
     * {@link Block}.
     * @return the graph transformation
     */
    private static GraphTransformation wrapForStatement() {
        return wrapInBlock(For.class, FOR_STATEMENT, FOR_STATEMENT__STATEMENT, "wrapForStatement");
    }

    /**
     * Creates a {@link GraphTransformation} that wraps the "do" statement of a {@link While} in a {@link Block} if is not a
     * {@link Block}.
     * @return the graph transformation
     */
    private static GraphTransformation wrapWhileStatement() {
        return wrapInBlock(While.class, WHILE_STATEMENT, WHILE_STATEMENT__STATEMENT, "wrapWhileStatement");
    }

    /**
     * Creates a {@link GraphTransformation} that wraps the "do" statement of a {@link While} in a {@link Block} if is not a
     * {@link Block}.
     * @return the graph transformation
     */
    private static GraphTransformation wrapDoStatement() {
        return wrapInBlock(DoWhile.class, DO_STATEMENT, DO_STATEMENT__STATEMENT, "wrapDoWhileStatement");
    }

    private static <T extends Node> GraphTransformation wrapInBlock(Class<T> tClass, StructuralRole role, final CpgEdge<T, Expression> blockEdge,
            String name) {
        SimpleGraphPattern<T> sourcePattern = new GraphPatternBuilder() {
            @Override
            public SimpleGraphPattern<T> build() {
                return create(tClass, role, property(notInstanceOf(blockEdge, Block.class)), related(blockEdge, Expression.class, THEN_STATEMENT));
            }
        }.build();

        SimpleGraphPattern<T> targetPattern = new GraphPatternBuilder() {
            @Override
            public SimpleGraphPattern<T> build() {
                return create(tClass, role, related(blockEdge, Block.class, StructuralRole.WRAPPING_BLOCK,
                        related(nthElement(BLOCK__STATEMENTS, 0), Expression.class, THEN_STATEMENT)));
            }
        }.build();
        return GraphTransformation.Builder.from(sourcePattern, targetPattern, name, OBLIGATORY).setExecutionOrder(ASCENDING_LOCATION).build();
    }

    /**
     * Creates a {@link GraphTransformation} that removes all {@link Method}s of a {@link Record} that contain only a
     * {@link Return} with a constant or field reference as the return value.
     * @return the graph transformation
     */
    private static GraphTransformation removeGetterMethod() {
        SimpleGraphPattern<Record> sourcePattern = new GraphPatternBuilder() {
            @Override
            public SimpleGraphPattern<Record> build() {
                return create(Record.class, CLASS_DECLARATION,
                        related1ToN(RECORD_DECLARATION__METHODS, Method.class, METHOD_DECLARATION, setRepresentingNode(), stopRecursion(),
                                related(VALUE_DECLARATION__TYPE, FunctionType.class, METHOD_TYPE, property(nElements(FUNCTION_TYPE__RETURN_TYPES, 1)),
                                        // ObjectType in contrast to void, which is an IncompleteType
                                        related(nthElement(FUNCTION_TYPE__RETURN_TYPES, 0), ObjectType.class, RETURN_TYPE)),
                                related(METHOD_DECLARATION__BODY, Block.class, METHOD_BLOCK, property(nElements(BLOCK__STATEMENTS, 1)),
                                        related(nthElement(BLOCK__STATEMENTS, 0), Return.class, RETURN_STATEMENT,
                                                property(nElements(RETURN_STATEMENT__RETURN_VALUES, 1)),
                                                related(nthElement(RETURN_STATEMENT__RETURN_VALUES, 0), Expression.class, RETURN_VALUE,
                                                        property(or(isConstant(), isFieldReference())))))));
            }
        }.build();

        SimpleGraphPattern<Record> targetPattern = new GraphPatternBuilder() {

            @Override
            public SimpleGraphPattern<Record> build() {
                return create(Record.class, CLASS_DECLARATION
                // remove Method
                );
            }
        }.build();

        return GraphTransformation.Builder.from(sourcePattern, targetPattern, "removeGetterMethod", CPG_TRANSFORM).build();
    }

    /**
     * Creates a {@link GraphTransformation} that replaces calls to Optional.of(x) with their argument x. The rule matches
     * the invoked method name, including calls written with a fully qualified class name or a static import.
     * @return the graph transformation
     */
    private static GraphTransformation removeOptionalOfCall() {
        MultiGraphPattern sourcePattern = new GraphPatternBuilder() {
            @Override
            public MultiGraphPattern build() {
                return multiRoot(wildcardParent(MemberCall.class, MEMBER_CALL,
                        related1ToN(CALL_EXPRESSION__INVOKES, Method.class, METHOD_DECLARATION,
                                property(attributeToStringEquals(NODE__NAME, "java.util.Optional.of"))),
                        property(nElements(CALL_EXPRESSION__ARGUMENTS, 1)),
                        related(nthElement(CALL_EXPRESSION__ARGUMENTS, 0), Expression.class, ARGUMENT)));
            }
        }.build();

        MultiGraphPattern targetPattern = new GraphPatternBuilder() {

            @Override
            public MultiGraphPattern build() {
                return multiRoot(
                        // replace Optional.of(x) by x
                        wildcardParent(Expression.class, ARGUMENT));

            }
        }.build();

        return GraphTransformation.Builder.from(sourcePattern, targetPattern, "removeOptionalOfCall", CPG_TRANSFORM).build();
    }

    /**
     * Creates a {@link GraphTransformation} that replaces calls to Optional.get() with the variable on which the method was
     * called.
     * @return the graph transformation
     */
    private static GraphTransformation removeOptionalGetCall() {
        MultiGraphPattern sourcePattern = new GraphPatternBuilder() {
            @Override
            public MultiGraphPattern build() {
                return multiRoot(wildcardParent(MemberCall.class, MEMBER_CALL, setRepresentingNode(), stopRecursion(),
                        related(CALL_EXPRESSION__CALLEE, MemberAccess.class, GETTER_METHOD_REFERENCE,
                                related(MEMBER_EXPRESSION__BASE, Expression.class, OPTIONAL_OBJECT)),
                        related1ToN(CALL_EXPRESSION__INVOKES, Method.class, METHOD_DECLARATION,
                                property(attributeToStringEquals(METHOD_DECLARATION__LOCAL_NAME, "get")),
                                related(METHOD_DECLARATION__RECORD_DECLARATION, Record.class, OPTIONAL_CLASS,
                                        // the name of a parameterized record includes its type arguments
                                        property(or(attributeToStringEquals(RECORD_DECLARATION__NAME, "java.util.Optional"),
                                                attributeToStringStartsWith(RECORD_DECLARATION__NAME, "java.util.Optional<"))))),
                        property(nElements(CALL_EXPRESSION__ARGUMENTS, 0))));
            }
        }.build();

        MultiGraphPattern targetPattern = new GraphPatternBuilder() {

            @Override
            public MultiGraphPattern build() {
                return multiRoot(
                        // replace Optional.get() by the proper value
                        wildcardParent(Expression.class, OPTIONAL_OBJECT));
            }
        }.build();

        return GraphTransformation.Builder.from(sourcePattern, targetPattern, "removeOptionalGetCall", CPG_TRANSFORM).build();
    }

}
