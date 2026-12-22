package de.jplag.java_cpg.transformation.matching.edges;

import static de.jplag.java_cpg.transformation.matching.edges.CpgEdge.optionalAstSlot;
import static de.jplag.java_cpg.transformation.matching.edges.IEdge.EdgeCategory.ANALYTIC;
import static de.jplag.java_cpg.transformation.matching.edges.IEdge.EdgeCategory.REFERENCE;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import de.fraunhofer.aisec.cpg.graph.AstNode;
import de.fraunhofer.aisec.cpg.graph.Component;
import de.fraunhofer.aisec.cpg.graph.Name;
import de.fraunhofer.aisec.cpg.graph.Node;
import de.fraunhofer.aisec.cpg.graph.declarations.Constructor;
import de.fraunhofer.aisec.cpg.graph.declarations.Declaration;
import de.fraunhofer.aisec.cpg.graph.declarations.Field;
import de.fraunhofer.aisec.cpg.graph.declarations.Function;
import de.fraunhofer.aisec.cpg.graph.declarations.Method;
import de.fraunhofer.aisec.cpg.graph.declarations.Namespace;
import de.fraunhofer.aisec.cpg.graph.declarations.Parameter;
import de.fraunhofer.aisec.cpg.graph.declarations.Record;
import de.fraunhofer.aisec.cpg.graph.declarations.TranslationUnit;
import de.fraunhofer.aisec.cpg.graph.declarations.ValueDeclaration;
import de.fraunhofer.aisec.cpg.graph.declarations.Variable;
import de.fraunhofer.aisec.cpg.graph.expressions.Assign;
import de.fraunhofer.aisec.cpg.graph.expressions.BinaryOperator;
import de.fraunhofer.aisec.cpg.graph.expressions.Block;
import de.fraunhofer.aisec.cpg.graph.expressions.Call;
import de.fraunhofer.aisec.cpg.graph.expressions.DeclarationStatement;
import de.fraunhofer.aisec.cpg.graph.expressions.DoWhile;
import de.fraunhofer.aisec.cpg.graph.expressions.Expression;
import de.fraunhofer.aisec.cpg.graph.expressions.For;
import de.fraunhofer.aisec.cpg.graph.expressions.ForEach;
import de.fraunhofer.aisec.cpg.graph.expressions.IfElse;
import de.fraunhofer.aisec.cpg.graph.expressions.MemberAccess;
import de.fraunhofer.aisec.cpg.graph.expressions.Reference;
import de.fraunhofer.aisec.cpg.graph.expressions.Return;
import de.fraunhofer.aisec.cpg.graph.expressions.Subscription;
import de.fraunhofer.aisec.cpg.graph.expressions.Throw;
import de.fraunhofer.aisec.cpg.graph.expressions.UnaryOperator;
import de.fraunhofer.aisec.cpg.graph.expressions.While;
import de.fraunhofer.aisec.cpg.graph.scopes.Scope;
import de.fraunhofer.aisec.cpg.graph.types.FunctionType;
import de.fraunhofer.aisec.cpg.graph.types.IncompleteType;
import de.fraunhofer.aisec.cpg.graph.types.ObjectType;
import de.fraunhofer.aisec.cpg.graph.types.Type;
import de.fraunhofer.aisec.cpg.sarif.PhysicalLocation;
import de.jplag.java_cpg.transformation.Casting;
import de.jplag.java_cpg.transformation.GraphTransformation.Builder;
import de.jplag.java_cpg.transformation.matching.pattern.WildcardGraphPattern;

/**
 * A constant class containing relevant {@link IEdge} objects.
 */
public class Edges {
    /**
     * A {@link Map} to retrieve all {@link IEdge}s with a specific source type.
     */
    private static final Map<Class<?>, List<IEdge<?, ?>>> edgesBySourceType;
    /**
     * A {@link Map} to retrieve all {@link IEdge}s with a specific target type.
     */
    private static final Map<Class<?>, List<IEdge<?, ?>>> edgesByTargetType;

    /**
     * An edge from an assign expression to its lhs.
     */
    public static final CpgEdge<Assign, Expression> ASSIGN_EXPRESSION__LHS = CpgEdge.listValued(Assign::getLhs, Assign::setLhs);
    /**
     * An edge from an assign expression to its rhs.
     */
    public static final CpgEdge<Assign, Expression> ASSIGN_EXPRESSION__RHS = CpgEdge.listValued(Assign::getRhs, Assign::setRhs);
    /**
     * An edge from a binary operator to its lhs.
     */
    public static final CpgEdge<BinaryOperator, Expression> BINARY_OPERATOR__LHS = new CpgEdge<>(BinaryOperator::getLhs, BinaryOperator::setLhs);
    /**
     * An edge from a binary operator to its operator code.
     */
    public static final CpgAttributeEdge<BinaryOperator, String> BINARY_OPERATOR__OPERATOR_CODE = new CpgAttributeEdge<>(
            BinaryOperator::getOperatorCode, BinaryOperator::setOperatorCode);
    /**
     * An edge from a binary operator to its rhs.
     */
    public static final CpgEdge<BinaryOperator, Expression> BINARY_OPERATOR__RHS = new CpgEdge<>(BinaryOperator::getRhs, BinaryOperator::setRhs);

    /**
     * An edge from a block to its statements.
     */
    public static final CpgMultiEdge<Block, Expression> BLOCK__STATEMENTS = CpgMultiEdge.astValued(Block::getStatementEdges);
    /**
     * An edge from a call expression to its arguments.
     */
    public static final CpgMultiEdge<Call, Expression> CALL_EXPRESSION__ARGUMENTS = CpgMultiEdge.astValued(Call::getArgumentEdges);
    /**
     * An edge from a call expression to its callee.
     */
    public static final CpgEdge<Call, Expression> CALL_EXPRESSION__CALLEE = new CpgEdge<>(Call::getCallee, Call::setCallee);
    /**
     * An edge from a call expression to its invokes.
     */
    public static final CpgMultiEdge<Call, Function> CALL_EXPRESSION__INVOKES = CpgMultiEdge.edgeValued(Call::getInvokeEdges, REFERENCE);
    /**
     * An edge from a component to its translation units.
     */
    public static final CpgMultiEdge<Component, TranslationUnit> COMPONENT__TRANSLATION_UNITS = CpgMultiEdge
            .astValued(Component::getTranslationUnitEdges);
    /**
     * An edge from a declaration statement to its declarations.
     */
    public static final CpgMultiEdge<DeclarationStatement, Declaration> DECLARATION_STATEMENT__DECLARATIONS = CpgMultiEdge
            .astValued(DeclarationStatement::getDeclarationEdges);

    /**
     * An edge from a field declaration to its modifiers.
     */
    public static final CpgAttributeEdge<Field, Set<String>> FIELD_DECLARATION__MODIFIERS = new CpgAttributeEdge<>(Field::getModifiers,
            Field::setModifiers);
    /**
     * The record containing every resolved use of the field, if there is exactly one.
     */
    public static final CpgEdge<Field, Record> FIELD_DECLARATION__ONLY_USING_RECORD = new CpgEdge<>(EdgeUtil::getOnlyUsingRecord, null, ANALYTIC);
    /**
     * An edge from a for-each statement to its body.
     */
    public static final CpgEdge<ForEach, Expression> FOR_EACH_STATEMENT__STATEMENT = optionalAstSlot(ForEach::getStatementEdge);
    /**
     * An edge from a for statement to its condition.
     */
    public static final CpgEdge<For, Expression> FOR_STATEMENT__CONDITION = optionalAstSlot(For::getConditionEdge);
    /**
     * An edge from a for statement to its initializer statement.
     */
    public static final CpgEdge<For, Expression> FOR_STATEMENT__INITIALIZER_STATEMENT = optionalAstSlot(For::getInitializerStatementEdge);
    /**
     * An edge from a for statement to its iteration statement.
     */
    public static final CpgEdge<For, Expression> FOR_STATEMENT__ITERATION_STATEMENT = optionalAstSlot(For::getIterationStatementEdge);
    /**
     * An edge from a for statement to its statement.
     */
    public static final CpgEdge<For, Expression> FOR_STATEMENT__STATEMENT = optionalAstSlot(For::getStatementEdge);
    /**
     * An edge from a function declaration to its overrides.
     */
    public static final CpgMultiEdge<Function, Function> FUNCTION_DECLARATION__OVERRIDES = CpgMultiEdge.nodeValued(Function::getOverrides, REFERENCE);
    /**
     * An edge from a function declaration to its overridden by.
     */
    public static final CpgMultiEdge<Function, Function> FUNCTION_DECLARATION__OVERRIDDEN_BY = CpgMultiEdge.nodeValued(Function::getOverriddenBy,
            REFERENCE);
    /**
     * An edge from a function type to its parameters.
     */
    public static final CpgMultiEdge<FunctionType, Type> FUNCTION_TYPE__PARAMETERS = CpgMultiEdge.nodeValued(FunctionType::getParameters);
    /**
     * An edge from a function type to its return types.
     */
    public static final CpgMultiEdge<FunctionType, Type> FUNCTION_TYPE__RETURN_TYPES = CpgMultiEdge.nodeValued(FunctionType::getReturnTypes);
    /**
     * An edge from an if statement to its condition.
     */
    public static final CpgEdge<IfElse, Expression> IF_STATEMENT__CONDITION = optionalAstSlot(IfElse::getConditionEdge);
    /**
     * An edge from an if statement to its else statement.
     */
    public static final CpgEdge<IfElse, Expression> IF_STATEMENT__ELSE_STATEMENT = optionalAstSlot(IfElse::getElseStatementEdge);
    /**
     * An edge from an if statement to its then statement.
     */
    public static final CpgEdge<IfElse, Expression> IF_STATEMENT__THEN_STATEMENT = optionalAstSlot(IfElse::getThenStatementEdge);
    /**
     * An edge from a member expression to its base.
     */
    public static final CpgEdge<MemberAccess, Expression> MEMBER_EXPRESSION__BASE = new CpgEdge<>(MemberAccess::getBase, MemberAccess::setBase);
    /**
     * An edge from a method declaration to its body.
     */
    public static final CpgEdge<Method, Expression> METHOD_DECLARATION__BODY = optionalAstSlot(Method::getBodyEdge);
    /**
     * An edge from a method declaration to its parameters.
     */
    public static final CpgMultiEdge<Method, Parameter> METHOD_DECLARATION__PARAMETERS = CpgMultiEdge.astValued(Method::getParameterEdges);
    /**
     * An edge from a method declaration to its record declaration.
     */
    public static final CpgEdge<Method, Record> METHOD_DECLARATION__RECORD_DECLARATION = new CpgEdge<>(Method::getRecordDeclaration,
            Method::setRecordDeclaration, REFERENCE);
    /**
     * An edge from a namespace declaration to its declarations.
     */
    public static final CpgMultiEdge<Namespace, Declaration> NAMESPACE_DECLARATION__DECLARATIONS = CpgMultiEdge
            .astValued(Namespace::getDeclarationEdges);
    /**
     * An edge from a node to its location.
     */
    public static final CpgAttributeEdge<Node, PhysicalLocation> NODE__LOCATION = new CpgAttributeEdge<>(Node::getLocation, Node::setLocation);
    /**
     * An edge from a node to the nearest record that encloses its scope.
     */
    public static final CpgEdge<Node, Record> NODE__ENCLOSING_RECORD = new CpgEdge<>(EdgeUtil::getRecord, null, ANALYTIC);
    /**
     * The record qualifying the field and its usages. Setting it updates their names after an AST move.
     */
    public static final CpgEdge<Field, Record> FIELD_DECLARATION__QUALIFYING_RECORD = new CpgEdge<>(NODE__ENCLOSING_RECORD::getRelated,
            EdgeUtil::requalifyField, REFERENCE);
    /**
     * An edge from a node to its name.
     */
    public static final CpgAttributeEdge<Declaration, Name> NODE__NAME = new CpgAttributeEdge<>(Node::getName, Node::setName);
    /**
     * An edge from a node to its local name.
     */
    public static final CpgAttributeEdge<Declaration, String> NODE__LOCAL_NAME = new CpgAttributeEdge<>(EdgeUtil::getLocalName, null);
    /**
     * An edge from a method declaration to its local name.
     */
    public static final CpgAttributeEdge<Method, String> METHOD_DECLARATION__LOCAL_NAME = new CpgAttributeEdge<>(EdgeUtil::getLocalName, null);

    /**
     * An edge from an object type to its record declaration.
     */
    public static final CpgEdge<ObjectType, Record> OBJECT_TYPE__RECORD_DECLARATION = new CpgEdge<>(ObjectType::getRecordDeclaration,
            ObjectType::setRecordDeclaration, REFERENCE);
    /**
     * An edge from a record declaration to its fields.
     */
    public static final CpgMultiEdge<Record, Field> RECORD_DECLARATION__FIELDS = CpgMultiEdge.astValued(Record::getFieldEdges);
    /**
     * An edge from a record declaration to its methods.
     */
    public static final CpgMultiEdge<Record, Method> RECORD_DECLARATION__METHODS = CpgMultiEdge.astValued(Record::getMethodEdges);
    /**
     * An edge from a record declaration to its name.
     */
    public static final CpgAttributeEdge<Record, Name> RECORD_DECLARATION__NAME = new CpgAttributeEdge<>(Node::getName, Node::setName);
    /**
     * An edge from a record declaration to its constructors.
     */
    public static final CpgMultiEdge<Record, Constructor> RECORD_DECLARATION__CONSTRUCTORS = CpgMultiEdge.astValued(Record::getConstructorEdges);
    /**
     * An edge from a record declaration to all of its declarations: fields, methods, constructors, nested records and
     * templates. Its targets are assembled from those child lists on each access, so changing the returned list does not
     * change the record.
     */
    public static final CpgMultiEdge<Record, Declaration> RECORD_DECLARATION__DECLARATIONS = CpgMultiEdge.nodeValued(Record::getDeclarations);
    /**
     * An edge from a record declaration to its statements, such as initializer blocks.
     */
    public static final CpgMultiEdge<Record, Expression> RECORD_DECLARATION__STATEMENTS = CpgMultiEdge.astValued(Record::getStatementEdges);
    /**
     * An edge from a reference to its refers to.
     */
    public static final CpgEdge<Reference, Declaration> REFERENCE__REFERS_TO = new CpgEdge<>(Reference::getRefersTo, Reference::setRefersTo,
            REFERENCE);
    /**
     * An edge from a return statement to its return values.
     */
    public static final CpgMultiEdge<Return, Expression> RETURN_STATEMENT__RETURN_VALUES = CpgMultiEdge.astValued(Return::getReturnValueEdges);

    /**
     * An edge from a subscript expression to its subscript expression.
     */
    public static final CpgEdge<Subscription, Expression> SUBSCRIPT_EXPRESSION__SUBSCRIPT_EXPRESSION = new CpgEdge<>(
            Subscription::getSubscriptExpression, Subscription::setSubscriptExpression);
    /**
     * An edge from a subscript expression to its array expression.
     */
    public static final CpgEdge<Subscription, Expression> SUBSCRIPT_EXPRESSION__ARRAY_EXPRESSION = new CpgEdge<>(Subscription::getArrayExpression,
            Subscription::setArrayExpression);
    /**
     * An edge from a translation unit to its declarations.
     */
    public static final CpgMultiEdge<TranslationUnit, Declaration> TRANSLATION_UNIT__DECLARATIONS = CpgMultiEdge
            .astValued(TranslationUnit::getDeclarationEdges);
    /**
     * An edge from a type to its type name.
     */
    public static final CpgAttributeEdge<IncompleteType, String> TYPE__TYPE_NAME = new CpgAttributeEdge<>(Type::getTypeName, null);
    /**
     * An edge from a throw to the expression that is thrown. CPG 8.3.0 represented a throw as a unary operator, so this is
     * the counterpart of {@link #UNARY_OPERATOR__INPUT} for the CPG 11 node.
     */
    public static final CpgEdge<Throw, Expression> THROW__EXCEPTION = optionalAstSlot(Throw::getExceptionEdge);
    /**
     * An edge from a unary operator to its input.
     */
    public static final CpgEdge<UnaryOperator, Expression> UNARY_OPERATOR__INPUT = new CpgEdge<>(UnaryOperator::getInput, UnaryOperator::setInput);
    /**
     * An edge from a unary operator to its operator code.
     */
    public static final CpgAttributeEdge<UnaryOperator, String> UNARY_OPERATOR__OPERATOR_CODE = new CpgAttributeEdge<>(UnaryOperator::getOperatorCode,
            UnaryOperator::setOperatorCode);
    /**
     * An edge from a value declaration to its usages.
     */
    public static final CpgMultiEdge<ValueDeclaration, Reference> VALUE_DECLARATION__USAGES = CpgMultiEdge.edgeValued(ValueDeclaration::getUsageEdges,
            REFERENCE);
    /**
     * An edge from a value declaration to its type.
     */
    public static final CpgEdge<ValueDeclaration, Type> VALUE_DECLARATION__TYPE = new CpgEdge<>(ValueDeclaration::getType, ValueDeclaration::setType);
    /**
     * An edge from a variable declaration to its initializer.
     */
    public static final CpgEdge<Variable, Expression> VARIABLE_DECLARATION__INITIALIZER = optionalAstSlot(Variable::getInitializerEdge);
    /**
     * A match-only relation to the node that owns a variable's scope, not the AST slot that holds the declaration.
     */
    public static final CpgEdge<Variable, AstNode> VARIABLE_DECLARATION__SCOPE_OWNER = new CpgEdge<>(variable -> {
        Scope scope = variable.getScope();
        return scope == null ? null : scope.getAstNode();
    }, null, ANALYTIC);
    /**
     * An edge from a while statement to its statement.
     */
    public static final CpgEdge<While, Expression> WHILE_STATEMENT__STATEMENT = optionalAstSlot(While::getStatementEdge);
    /**
     * An edge from a while statement to its condition.
     */
    public static final CpgEdge<While, Expression> WHILE_STATEMENT__CONDITION = optionalAstSlot(While::getConditionEdge);

    /**
     * An edge from a do statement to its statement.
     */
    public static final CpgEdge<DoWhile, Expression> DO_STATEMENT__STATEMENT = optionalAstSlot(DoWhile::getStatementEdge);
    /**
     * An edge from a do statement to its condition.
     */
    public static final CpgEdge<DoWhile, Expression> DO_STATEMENT__CONDITION = optionalAstSlot(DoWhile::getConditionEdge);

    static {
        edgesBySourceType = new HashMap<>();
        edgesByTargetType = new HashMap<>();

        register(ASSIGN_EXPRESSION__LHS, Assign.class, Expression.class);
        register(ASSIGN_EXPRESSION__RHS, Assign.class, Expression.class);
        register(BINARY_OPERATOR__LHS, BinaryOperator.class, Expression.class);
        register(BINARY_OPERATOR__RHS, BinaryOperator.class, Expression.class);
        register(BLOCK__STATEMENTS, Block.class, Expression.class);
        register(CALL_EXPRESSION__ARGUMENTS, Call.class, Expression.class);
        register(CALL_EXPRESSION__CALLEE, Call.class, Expression.class);
        register(DECLARATION_STATEMENT__DECLARATIONS, DeclarationStatement.class, Declaration.class);
        register(DO_STATEMENT__CONDITION, DoWhile.class, Expression.class);
        register(DO_STATEMENT__STATEMENT, DoWhile.class, Expression.class);
        register(FOR_EACH_STATEMENT__STATEMENT, ForEach.class, Expression.class);
        register(FOR_STATEMENT__CONDITION, For.class, Expression.class);
        register(FOR_STATEMENT__INITIALIZER_STATEMENT, For.class, Expression.class);
        register(FOR_STATEMENT__ITERATION_STATEMENT, For.class, Expression.class);
        register(FOR_STATEMENT__STATEMENT, For.class, Expression.class);
        register(FUNCTION_TYPE__PARAMETERS, FunctionType.class, Type.class);
        register(FUNCTION_TYPE__RETURN_TYPES, FunctionType.class, Type.class);
        register(IF_STATEMENT__CONDITION, IfElse.class, Expression.class);
        register(IF_STATEMENT__ELSE_STATEMENT, IfElse.class, Expression.class);
        register(IF_STATEMENT__THEN_STATEMENT, IfElse.class, Expression.class);
        register(MEMBER_EXPRESSION__BASE, MemberAccess.class, Expression.class);
        register(METHOD_DECLARATION__BODY, Method.class, Expression.class);
        register(METHOD_DECLARATION__PARAMETERS, Method.class, Parameter.class);
        register(METHOD_DECLARATION__RECORD_DECLARATION, Method.class, Record.class);
        register(NAMESPACE_DECLARATION__DECLARATIONS, Namespace.class, Declaration.class);
        register(RECORD_DECLARATION__FIELDS, Record.class, Field.class);
        register(RECORD_DECLARATION__METHODS, Record.class, Method.class);
        register(RETURN_STATEMENT__RETURN_VALUES, Return.class, Expression.class);
        register(SUBSCRIPT_EXPRESSION__ARRAY_EXPRESSION, Subscription.class, Expression.class);
        register(SUBSCRIPT_EXPRESSION__SUBSCRIPT_EXPRESSION, Subscription.class, Expression.class);
        register(TRANSLATION_UNIT__DECLARATIONS, TranslationUnit.class, Declaration.class);
        register(THROW__EXCEPTION, Throw.class, Expression.class);
        register(UNARY_OPERATOR__INPUT, UnaryOperator.class, Expression.class);
        register(VALUE_DECLARATION__TYPE, ValueDeclaration.class, Type.class);
        register(VARIABLE_DECLARATION__INITIALIZER, Variable.class, Expression.class);
        register(WHILE_STATEMENT__CONDITION, While.class, Expression.class);
        register(WHILE_STATEMENT__STATEMENT, While.class, Expression.class);
    }

    private Edges() {
        /* should not be instantiated */
    }

    /**
     * Registers an AST edge type to be found by {@link WildcardGraphPattern}s and by the general {@link Builder}.
     * @param edge the edge
     * @param sClass node class of the edge source
     * @param tClass node class of the edge target
     * @param <T> type of the edge source
     * @param <R> type of the related node
     */
    private static <T extends Node, R extends Node> void register(IEdge<T, R> edge, Class<T> sClass, Class<R> tClass) {
        edge.setSourceClass(sClass);
        edge.setRelatedClass(tClass);
        edgesBySourceType.computeIfAbsent(sClass, c -> new ArrayList<>()).add(edge);
        edgesByTargetType.computeIfAbsent(tClass, c -> new ArrayList<>()).add(edge);
    }

    /**
     * Gets the list of edges with the given node class as target.
     * @param tClass the target node class
     * @param consumer receives the resulting edges
     * @param <R> the related node type
     */
    public static <R extends Node> void getEdgesToType(Class<R> tClass, Consumer<IEdge<? extends Node, ? super R>> consumer) {
        Class<? super R> type = tClass;
        while (Node.class.isAssignableFrom(type)) {
            edgesByTargetType.getOrDefault(type, List.of()).stream().map(Casting::<R>cast).forEach(consumer);
            type = getSuperclass(type);
        }
    }

    private static <T extends Node> Class<? super T> getSuperclass(Class<? super T> type) {
        if (!type.getSuperclass().equals(type)) {
            return type.getSuperclass();
        }
        return Casting.castType(type.getGenericSuperclass());
    }

}
