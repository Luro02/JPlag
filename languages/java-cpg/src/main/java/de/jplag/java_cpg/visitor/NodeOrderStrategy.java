package de.jplag.java_cpg.visitor;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.jetbrains.annotations.NotNull;

import de.fraunhofer.aisec.cpg.TranslationResult;
import de.fraunhofer.aisec.cpg.graph.AstNode;
import de.fraunhofer.aisec.cpg.graph.Component;
import de.fraunhofer.aisec.cpg.graph.declarations.Enumeration;
import de.fraunhofer.aisec.cpg.graph.declarations.Function;
import de.fraunhofer.aisec.cpg.graph.declarations.Method;
import de.fraunhofer.aisec.cpg.graph.declarations.Namespace;
import de.fraunhofer.aisec.cpg.graph.declarations.Record;
import de.fraunhofer.aisec.cpg.graph.declarations.TranslationUnit;
import de.fraunhofer.aisec.cpg.graph.expressions.Block;
import de.fraunhofer.aisec.cpg.graph.expressions.Call;
import de.fraunhofer.aisec.cpg.graph.expressions.CatchClause;
import de.fraunhofer.aisec.cpg.graph.expressions.DoWhile;
import de.fraunhofer.aisec.cpg.graph.expressions.For;
import de.fraunhofer.aisec.cpg.graph.expressions.ForEach;
import de.fraunhofer.aisec.cpg.graph.expressions.IfElse;
import de.fraunhofer.aisec.cpg.graph.expressions.Switch;
import de.fraunhofer.aisec.cpg.graph.expressions.Synchronized;
import de.fraunhofer.aisec.cpg.graph.expressions.Try;
import de.fraunhofer.aisec.cpg.graph.expressions.While;
import de.fraunhofer.aisec.cpg.helpers.SubgraphWalker;
import de.fraunhofer.aisec.cpg.processing.IStrategy;
import de.fraunhofer.aisec.cpg.processing.strategy.Strategy;
import de.jplag.java_cpg.token.TokenIdentityTracker;

import com.google.common.collect.Iterators;
import kotlin.Unit;
import kotlin.jvm.functions.Function1;

/**
 * This class defines the order of visitation of the CPG {@link AstNode}s.
 */
public class NodeOrderStrategy implements IStrategy<AstNode> {

    private static final boolean USE_CALL_GRAPH_ORDER = true;
    private List<Method> methodOrder;

    /**
     * Creates a new {@link NodeOrderStrategy}.
     */
    public NodeOrderStrategy() {
        // nothing to do yet
    }

    @Override
    @NotNull
    public Iterator<AstNode> getIterator(AstNode node) {
        return switch (node) {
            case TranslationResult translationResult -> {
                this.methodOrder = new MethodOrderStrategy().setupMethodCallGraphOrder(translationResult);
                yield Strategy.INSTANCE.AST_FORWARD(node);
            }
            case Component c -> walkComponent(c);
            case TranslationUnit tu -> walkTranslationUnit(tu);
            case Record recordDecl -> walkRecord(recordDecl);
            case Method methodDecl -> Iterators.concat(methodDecl.getParameters().iterator(),
                    Stream.<AstNode>ofNullable(methodDecl.getBody()).iterator());
            case While whileStatement -> children(whileStatement.getConditionDeclaration(), whileStatement.getCondition(),
                    whileStatement.getStatement());
            case DoWhile doStatement -> children(doStatement.getStatement(), doStatement.getCondition());
            case For forStatement -> children(forStatement.getInitializerStatement(), forStatement.getConditionDeclaration(),
                    forStatement.getCondition(), forStatement.getIterationStatement(), forStatement.getStatement());
            case ForEach forEachStatement -> children(forEachStatement.getVariable(), forEachStatement.getIterable(),
                    forEachStatement.getStatement());
            case IfElse ifStatement -> children(ifStatement.getInitializerStatement(), ifStatement.getConditionDeclaration(),
                    ifStatement.getCondition(), ifStatement.getThenStatement(), ifStatement.getElseStatement());
            case Switch switchStatement -> children(switchStatement.getInitializerStatement(), switchStatement.getSelectorDeclaration(),
                    switchStatement.getSelector(), switchStatement.getStatement());
            case Synchronized synchronizedStatement -> children(synchronizedStatement.getExpression(), synchronizedStatement.getBlock());
            case Try tryStatement -> Iterators.concat(tryStatement.getResources().iterator(), children(tryStatement.getTryBlock()),
                    tryStatement.getCatchClauses().iterator(), children(tryStatement.getFinallyBlock()));
            case CatchClause catchClause -> children(catchClause.getParameter(), catchClause.getBody());
            case Block block -> block.getStatements().stream().<AstNode>map(statement -> statement).iterator();
            case Call call -> Iterators.concat(children(call.getCallee()), call.getArguments().iterator());
            default -> Strategy.INSTANCE.AST_FORWARD(node);
        };
    }

    private static Iterator<AstNode> children(AstNode... nodes) {
        return Stream.of(nodes).filter(Objects::nonNull).iterator();
    }

    /**
     * Traverses structural children, visiting calls after their receiver and arguments.
     * @param root the traversal root
     * @param onVisit the node visitor
     * @param onExit the node exit handler
     */
    public void walk(AstNode root, Consumer<? super AstNode> onVisit, Consumer<? super AstNode> onExit) {
        walk(root, onVisit, onExit, this::getIterator);
    }

    /**
     * Traverses structural children in token order, omitting selected nodes and their descendants.
     * @param root the traversal root
     * @param skipSubtree selects roots that neither visitor should see
     * @param onVisit the node visitor
     * @param onExit the node exit handler
     */
    public void walk(AstNode root, Predicate<? super AstNode> skipSubtree, Consumer<? super AstNode> onVisit, Consumer<? super AstNode> onExit) {
        if (!skipSubtree.test(root)) {
            walk(root, onVisit, onExit, node -> Iterators.filter(getIterator(node), child -> !skipSubtree.test(child)));
        }
    }

    private void walk(AstNode root, Consumer<? super AstNode> onVisit, Consumer<? super AstNode> onExit,
            Function1<AstNode, Iterator<AstNode>> successors) {
        Deque<AstNode> stack = new ArrayDeque<>();
        Consumer<AstNode> exit = node -> {
            if (node instanceof Call) {
                onVisit.accept(node);
            }
            onExit.accept(node);
        };
        var walker = new SubgraphWalker.IterativeGraphWalker<AstNode>(successors);
        walker.registerOnNodeVisit((node, parent) -> {
            while (!stack.isEmpty() && stack.peek() != parent) {
                exit.accept(stack.pop());
            }
            if (!(node instanceof Call)) {
                onVisit.accept(node);
            }
            stack.push(node);
            return Unit.INSTANCE;
        });
        walker.iterate(root);
        while (!stack.isEmpty()) {
            exit.accept(stack.pop());
        }
    }

    private static Iterator<AstNode> walkTranslationUnit(TranslationUnit tu) {
        return getTopLevelRecords(tu).stream().<AstNode>map(record -> record).iterator();
    }

    private static Iterator<AstNode> walkComponent(Component component) {
        // FIXME: Keep file order stable until the parsing API handles sorting: https://github.com/jplag/JPlag/issues/3001
        var files = component.getTranslationUnits().stream().sorted(Comparator.comparing(tu -> TokenIdentityTracker.sourceFile(tu).toString()))
                .collect(Collectors.partitioningBy(tu -> getTopLevelRecords(tu).stream().anyMatch(NodeOrderStrategy::isMainClass)));

        return Iterators.concat(files.get(true).iterator(), files.get(false).iterator());
    }

    private static boolean isMainClass(Record recordDeclaration) {
        return recordDeclaration.getMethods().stream().anyMatch(NodeOrderStrategy::isMainMethod);
    }

    private static List<Record> getTopLevelRecords(AstNode node) {
        List<Record> result = new ArrayList<>();
        Deque<AstNode> declarations = new ArrayDeque<>(List.of(node));
        while (!declarations.isEmpty()) {
            AstNode declaration = declarations.removeFirst();
            Collection<? extends AstNode> children = switch (declaration) {
                case Component component -> component.getTranslationUnits();
                case TranslationUnit tu -> tu.getDeclarations();
                case Namespace namespace -> namespace.getDeclarations();
                case Record record -> {
                    result.add(record);
                    yield List.of();
                }
                default -> List.of();
            };

            for (AstNode child : children) {
                if (child != null) {
                    declarations.addLast(child);
                }
            }
        }
        return result;
    }

    private Iterator<AstNode> walkRecord(Record recordDecl) {
        var methods = Stream.concat(recordDecl.getConstructors().stream(), recordDecl.getMethods().stream()).filter(Method::hasBody)
                .sorted(methodComparator()).iterator();

        return Iterators.concat(recordDecl instanceof Enumeration enumDecl ? enumDecl.getEntries().iterator() : Collections.emptyIterator(),
                recordDecl.getFields().iterator(), methods, recordDecl.getTemplates().iterator(), recordDecl.getRecords().iterator());
    }

    static boolean isMainMethod(Function function) {
        return function instanceof Method method && method.isStatic() && method.getName().getLocalName().equals("main")
                && method.getReturnTypes().size() == 1 && method.getReturnTypes().getFirst().getTypeName().equals("void");
    }

    private Comparator<Method> methodComparator() {
        Comparator<Method> sourceOrder = Comparator.comparing(method -> method.getLocation() == null ? null : method.getLocation().getRegion(),
                Comparator.nullsLast(Comparator.naturalOrder()));
        if (!USE_CALL_GRAPH_ORDER || methodOrder == null) {
            return sourceOrder;
        }

        return Comparator.<Method>comparingInt(method -> {
            int index = methodOrder.indexOf(method);
            return index < 0 ? Integer.MAX_VALUE : index;
        }).thenComparing(sourceOrder);
    }
}
