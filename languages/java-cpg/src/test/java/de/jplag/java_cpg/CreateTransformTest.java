package de.jplag.java_cpg;

import static de.jplag.java_cpg.transformation.TransformationRepository.forStatementToWhileStatement;
import static de.jplag.java_cpg.transformation.TransformationRepository.inlineSingleUseVariable;
import static de.jplag.java_cpg.transformation.TransformationRepository.moveConstantToOnlyUsingClass;
import static de.jplag.java_cpg.transformation.TransformationRepository.removeAssertion;
import static de.jplag.java_cpg.transformation.TransformationRepository.removeGetterMethod;
import static de.jplag.java_cpg.transformation.TransformationRepository.removeOptionalGetCall;
import static de.jplag.java_cpg.transformation.TransformationRepository.removeOptionalOfCall;
import static de.jplag.java_cpg.transformation.TransformationRepository.removeUnusedVariableDeclaration;
import static de.jplag.java_cpg.transformation.matching.edges.Edges.BLOCK__STATEMENTS;
import static de.jplag.java_cpg.transformation.matching.edges.Edges.FIELD_DECLARATION__QUALIFYING_RECORD;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.fraunhofer.aisec.cpg.TranslationContext;
import de.fraunhofer.aisec.cpg.TranslationResult;
import de.fraunhofer.aisec.cpg.graph.AstNode;
import de.fraunhofer.aisec.cpg.graph.Name;
import de.fraunhofer.aisec.cpg.graph.Node;
import de.fraunhofer.aisec.cpg.graph.declarations.Field;
import de.fraunhofer.aisec.cpg.graph.declarations.Function;
import de.fraunhofer.aisec.cpg.graph.declarations.Record;
import de.fraunhofer.aisec.cpg.graph.declarations.Variable;
import de.fraunhofer.aisec.cpg.graph.edges.flows.ContextSensitiveDataflow;
import de.fraunhofer.aisec.cpg.graph.edges.flows.Dataflow;
import de.fraunhofer.aisec.cpg.graph.edges.flows.FieldDataflowGranularity;
import de.fraunhofer.aisec.cpg.graph.edges.flows.FullDataflowGranularity;
import de.fraunhofer.aisec.cpg.graph.edges.flows.Granularity;
import de.fraunhofer.aisec.cpg.graph.expressions.Assert;
import de.fraunhofer.aisec.cpg.graph.expressions.Assign;
import de.fraunhofer.aisec.cpg.graph.expressions.BinaryOperator;
import de.fraunhofer.aisec.cpg.graph.expressions.Block;
import de.fraunhofer.aisec.cpg.graph.expressions.Break;
import de.fraunhofer.aisec.cpg.graph.expressions.Call;
import de.fraunhofer.aisec.cpg.graph.expressions.CatchClause;
import de.fraunhofer.aisec.cpg.graph.expressions.Continue;
import de.fraunhofer.aisec.cpg.graph.expressions.DeclarationStatement;
import de.fraunhofer.aisec.cpg.graph.expressions.For;
import de.fraunhofer.aisec.cpg.graph.expressions.ForEach;
import de.fraunhofer.aisec.cpg.graph.expressions.IfElse;
import de.fraunhofer.aisec.cpg.graph.expressions.MemberAccess;
import de.fraunhofer.aisec.cpg.graph.expressions.Reference;
import de.fraunhofer.aisec.cpg.graph.expressions.Return;
import de.fraunhofer.aisec.cpg.graph.expressions.Throw;
import de.fraunhofer.aisec.cpg.graph.expressions.UnaryOperator;
import de.fraunhofer.aisec.cpg.graph.expressions.While;
import de.fraunhofer.aisec.cpg.graph.types.ObjectType;
import de.fraunhofer.aisec.cpg.helpers.SubgraphWalker;
import de.jplag.ParsingException;
import de.jplag.java_cpg.transformation.GraphTransformation;
import de.jplag.java_cpg.transformation.TransformationRepository;
import de.jplag.java_cpg.transformation.matching.CpgIsomorphismDetector;
import de.jplag.java_cpg.transformation.matching.edges.CpgNthEdge;
import de.jplag.java_cpg.transformation.matching.edges.EdgeUtil;
import de.jplag.java_cpg.transformation.matching.pattern.GraphPattern;
import de.jplag.java_cpg.transformation.matching.pattern.Match;
import de.jplag.java_cpg.transformation.operations.GraphMutationContext;
import de.jplag.java_cpg.transformation.operations.RemoveOperation;
import de.jplag.java_cpg.transformation.operations.TransformationUtil;

/**
 * Tests the creation of transformations.
 */
public class CreateTransformTest extends AbstractJavaCpgLanguageTest {

    private CpgIsomorphismDetector detector;

    @TempDir
    private Path directory;

    static Stream<Arguments> provideTuples() {
        return Stream.of(Arguments.of("UnusedVariableDeclaration.java", TransformationRepository.removeUnusedVariableDeclaration, Variable.class),
                Arguments.of("IfElseWithNegatedCondition.java", TransformationRepository.ifWithNegatedConditionResolution, IfElse.class));
    }

    @ParameterizedTest
    @MethodSource("provideTuples")
    void createTransformTest(String fileName, GraphTransformation transformation) throws ParsingException, InterruptedException {

        Set<Path> files = Set.of(BASE_PATH.resolve(fileName));
        CpgAdapter cpgAdapter = new CpgAdapter();
        cpgAdapter.clearTransformations();
        TranslationResult graph = cpgAdapter.translate(files);

        detector = new CpgIsomorphismDetector();
        detector.loadGraph(graph);

        instantiate(transformation, graph.getFinalCtx());

    }

    @ParameterizedTest
    @ValueSource(strings = {"&&", "||"})
    void inliningPreservesShortCircuitBranches(String operator) throws Exception {
        var expression = assertBranches(
                "class Example { static boolean test(int input) { boolean positive = input > 0; return positive " + operator + " input < 10; } }",
                operator, inlineSingleUseVariable);
        assertInstanceOf(BinaryOperator.class, expression.getLhs());
    }

    @ParameterizedTest
    @ValueSource(strings = {"&&", "||"})
    void inliningTheRightOperandPreservesShortCircuitBranches(String operator) throws Exception {
        var expression = assertBranches(
                "class Example { static boolean test(int input) { boolean positive = input > 0; return input < 10 " + operator + " positive; } }",
                operator, inlineSingleUseVariable);
        assertInstanceOf(BinaryOperator.class, expression.getRhs());
    }

    @Test
    void inliningKeepsVariableDecrementedInLoopCondition() throws Exception {
        var function = testFunction(translate("""
                import java.util.Scanner;
                class Example {
                    static void test(Scanner scanner) {
                        int remaining = scanner.nextInt();
                        while (remaining-- > 0) { System.out.println(scanner.nextInt()); }
                    }
                }
                """, inlineSingleUseVariable));

        assertTrue(
                SubgraphWalker.INSTANCE.flattenAST(function, node -> false).stream()
                        .anyMatch(node -> node instanceof Variable variable && "remaining".equals(variable.getName().getLocalName())),
                "The declaration must stay because the loop condition writes the variable");
    }

    @Test
    void getterRemovalAlsoRemovesStaticGetters() throws Exception {
        var graph = translate("""
                class Example {
                    static int total;
                    int count;
                    static int getTotal() { return total; }
                    int getCount() { return count; }
                    int getDouble() { return count * 2; }
                }
                """, removeGetterMethod);

        var example = SubgraphWalker.INSTANCE.flattenAST(graph, node -> false).stream().filter(Record.class::isInstance).map(Record.class::cast)
                .filter(record -> "Example".equals(record.getName().getLocalName())).findFirst().orElseThrow();
        assertEquals(List.of("getDouble"), example.getMethods().stream().map(method -> method.getName().getLocalName()).toList());
    }

    @Test
    void unusedDeclarationRemovalKeepsTryResources() throws Exception {
        var graph = translate("""
                class Example {
                    static class Resource implements AutoCloseable { public void close() {} }
                    static void use(Object value) {}
                    static void test() {
                        int plain = 1;
                        try (Resource unread = new Resource()) { int insideTry = 2; }
                        try (Resource read = new Resource()) { use(read); }
                        try (Resource first = new Resource(); Resource second = new Resource()) { use(second); }
                        try (Resource outer = new Resource()) {
                            try (Resource nested = new Resource()) { int nestedLocal = 3; }
                        }
                    }
                }
                """, removeUnusedVariableDeclaration);

        var remaining = SubgraphWalker.INSTANCE.flattenAST(testFunction(graph), node -> false).stream().filter(Variable.class::isInstance)
                .map(variable -> variable.getName().getLocalName()).collect(Collectors.toSet());
        assertTrue(remaining.containsAll(Set.of("unread", "read", "first", "second", "outer", "nested")), remaining::toString);
        assertTrue(Collections.disjoint(remaining, Set.of("plain", "insideTry", "nestedLocal")), remaining::toString);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Origin.VALUE + Origin.VALUE + Origin.VALUE", "defining.Origin.VALUE + defining.Origin.VALUE + defining.Origin.VALUE",
            "VALUE + VALUE + VALUE", "VALUE + Origin.VALUE + VALUE"})
    void constantRelocationKeepsEveryUseBoundToTheMovedField(String expression) throws Exception {
        var graph = relocateConstant("class Destination { int read() { return " + expression + "; } }");
        var origin = findRecord(graph, "Origin");
        var destination = findRecord(graph, "Destination");

        assertTrue(origin.getFields().isEmpty());
        var field = destination.getFields().getFirst();
        assertSame(destination, field.getAstParent());
        assertSame(destination, field.getScope().getAstNode());
        assertEquals(destination.getName(), field.getName().getParent());
        assertEquals(3, field.getUsages().size());
        for (var usage : assertConstantUses(destination, field, 3)) {
            assertEquals(field.getName(), usage.getName());
            var incoming = usage.getPrevDFGEdges().stream().filter(edge -> edge.getStart() == field).findFirst().orElseThrow();
            assertTrue(field.getNextDFGEdges().contains(incoming));
        }
    }

    @Test
    void constantRelocationKeepsAFieldUsedFromDifferentRecordsInItsOwner() throws Exception {
        var graph = relocateConstant("""
                class Destination { int read() { return VALUE; } }
                class Other { int read() { return Origin.VALUE; } }
                """);
        var origin = findRecord(graph, "Origin");
        var destination = findRecord(graph, "Destination");
        var other = findRecord(graph, "Other");

        var field = origin.getFields().getFirst();
        assertSame(origin, field.getAstParent());
        assertSame(origin, field.getScope().getAstNode());
        assertTrue(destination.getFields().isEmpty());
        assertTrue(other.getFields().isEmpty());
        assertConstantUses(destination, field, 1);
        assertConstantUses(other, field, 1);
    }

    @Test
    void constantRelocationKeepsAFieldAccessWithAnEvaluatedReceiverInItsOwner() throws Exception {
        var graph = relocateConstant("""
                class Destination {
                    Origin receiver() { return null; }
                    int read() { return receiver().VALUE; }
                }
                """);
        var origin = findRecord(graph, "Origin");
        var destination = findRecord(graph, "Destination");

        var field = origin.getFields().getFirst();
        var usage = assertInstanceOf(MemberAccess.class, assertConstantUses(destination, field, 1).getFirst());
        assertInstanceOf(Call.class, usage.getBase());
        assertTrue(destination.getFields().isEmpty());
    }

    @Test
    void constantRelocationMovesTheFieldSymbolToTheDestinationScope() throws Exception {
        var graph = relocateConstant("class Destination { int read() { return Origin.VALUE; } }");
        var origin = findRecord(graph, "Origin");
        var destination = findRecord(graph, "Destination");
        var scopeManager = graph.getFinalCtx().getScopeManager();

        var field = destination.getFields().getFirst();
        assertEquals(0, symbolEntries(scopeManager.lookupScope(origin).getSymbols(), field));
        assertEquals(1, symbolEntries(scopeManager.lookupScope(destination).getSymbols(), field));
    }

    @Test
    void requalifyingAFieldReattachesEveryIncidentDataflowEdgeObject() throws Exception {
        var fixture = memberAccessFixture();
        var affected = Collections.<Node>newSetFromMap(new IdentityHashMap<>());
        affected.add(fixture.field());
        affected.addAll(fixture.field().getUsages());
        fixture.accesses().forEach(access -> affected.add(access.getBase()));
        var before = dataflowSnapshot(affected);

        FIELD_DECLARATION__QUALIFYING_RECORD.setter().accept(fixture.field(), fixture.destination());

        assertEquals(before.keySet(), dataflowSnapshot(affected).keySet());
        for (var entry : before.entrySet()) {
            Dataflow edge = entry.getKey();
            assertSame(entry.getValue().start(), edge.getStart());
            assertSame(entry.getValue().end(), edge.getEnd());
            assertSame(entry.getValue().type(), edge.getClass());
            assertSame(entry.getValue().granularity(), edge.getGranularity());
            assertEquals(entry.getValue().name(), edge.getName());
            assertEquals(1, identityCount(edge.getStart().getNextDFGEdges(), edge));
            assertEquals(1, identityCount(edge.getEnd().getPrevDFGEdges(), edge));
            // Endpoint names feed the edge hash: a hash-based lookup fails if the edge sits in a stale bucket.
            assertTrue(edge.getStart().getNextDFGEdges().contains(edge));
            assertTrue(edge.getEnd().getPrevDFGEdges().contains(edge));
        }
        assertTrue(fixture.sink().getPrevDFGEdges().size() > 2, "the sink must use hash-based storage");
    }

    @Test
    void requalifyingAFieldRetargetsMemberAccessReceiversToTheNewOwner() throws Exception {
        var fixture = memberAccessFixture();
        assertTrue(EdgeUtil.canRequalifyFieldUsages(fixture.field()));

        FIELD_DECLARATION__QUALIFYING_RECORD.setter().accept(fixture.field(), fixture.destination());

        assertEquals(new Name("VALUE", fixture.destination().getName(), "."), fixture.field().getName());
        for (var access : fixture.accesses()) {
            assertSame(fixture.field(), access.getRefersTo());
            assertEquals(fixture.field().getName(), access.getName());
            var base = assertInstanceOf(Reference.class, access.getBase());
            assertSame(fixture.destination(), base.getRefersTo());
            assertEquals(fixture.destination().getName(), base.getName());
            var type = assertInstanceOf(ObjectType.class, base.getType());
            assertSame(fixture.destination(), type.getRecordDeclaration());
            assertEquals(fixture.destination().getName(), type.getName());
        }
        for (var usage : fixture.field().getUsages()) {
            assertSame(fixture.field(), usage.getRefersTo());
        }
    }

    /**
     * Parsed Java yields flat references for class-qualified constants, so receivers that name the defining class are added
     * as {@link MemberAccess} nodes by hand. Edges with metadata and a sink with more than two incoming edges cover the
     * hash-based edge storage.
     */
    private MemberAccessFixture memberAccessFixture() throws Exception {
        var graph = translateConstantFixture("class Destination { int read() { return Origin.VALUE + Origin.VALUE + Origin.VALUE; } }");
        var origin = findRecord(graph, "Origin");
        var destination = findRecord(graph, "Destination");
        var field = origin.getFields().getFirst();

        var sink = new Reference();
        sink.setName(new Name("sink", null, "."));
        var accesses = new ArrayList<MemberAccess>();
        for (int i = 0; i < 3; i++) {
            var base = new Reference();
            base.setName(origin.getName());
            base.setRefersTo(origin);
            base.setType(origin.toType());
            var access = new MemberAccess();
            access.setName(field.getName());
            access.setBase(base);
            access.setRefersTo(field);

            var partial = new Dataflow(base, access, new FieldDataflowGranularity(field), false, null);
            partial.setName("partial");
            base.getNextDFGEdges().add(partial);
            field.getNextDFGEdges().add(new ContextSensitiveDataflow(field, access, FullDataflowGranularity.INSTANCE, List.of(), false, null));
            access.getNextDFGEdges().add(new Dataflow(access, sink, FullDataflowGranularity.INSTANCE, false, null));
            accesses.add(access);
        }
        return new MemberAccessFixture(field, destination, List.copyOf(accesses), sink);
    }

    private record MemberAccessFixture(Field field, Record destination, List<MemberAccess> accesses, Reference sink) {
    }

    private record DataflowState(Node start, Node end, Class<?> type, Granularity granularity, String name) {
    }

    private static Map<Dataflow, DataflowState> dataflowSnapshot(Set<Node> nodes) {
        Map<Dataflow, DataflowState> snapshot = new IdentityHashMap<>();
        for (Node node : nodes) {
            for (var edges : List.of(node.getPrevDFGEdges(), node.getNextDFGEdges())) {
                for (Dataflow edge : edges) {
                    snapshot.put(edge, new DataflowState(edge.getStart(), edge.getEnd(), edge.getClass(), edge.getGranularity(), edge.getName()));
                }
            }
        }
        return snapshot;
    }

    private static long identityCount(Iterable<Dataflow> edges, Dataflow edge) {
        long count = 0;
        for (Dataflow candidate : edges) {
            if (candidate == edge) {
                count++;
            }
        }
        return count;
    }

    private static long symbolEntries(Map<String, ? extends List<? extends Node>> symbols, Field field) {
        return symbols.values().stream().flatMap(List::stream).filter(declaration -> declaration == field).count();
    }

    private TranslationResult relocateConstant(String classes) throws Exception {
        return translateConstantFixture(classes, moveConstantToOnlyUsingClass);
    }

    private TranslationResult translateConstantFixture(String classes, GraphTransformation... transformations) throws Exception {
        Path origin = Files.createDirectory(directory.resolve("defining")).resolve("Origin.java");
        Path usage = Files.createDirectory(directory.resolve("using")).resolve("Destination.java");
        Files.writeString(origin, "package defining; public class Origin { public static final int VALUE = 7; }");
        Files.writeString(usage, """
                package using;
                import defining.Origin;
                import static defining.Origin.VALUE;
                """ + classes);
        var adapter = new CpgAdapter(transformations);
        adapter.setReorderingEnabled(false);
        return adapter.translate(Set.of(origin, usage));
    }

    private static Record findRecord(TranslationResult graph, String name) {
        return SubgraphWalker.INSTANCE.flattenAST(graph, node -> false).stream().filter(Record.class::isInstance).map(Record.class::cast)
                .filter(record -> name.equals(record.getName().getLocalName())).findFirst().orElseThrow();
    }

    private static List<Reference> assertConstantUses(Record record, Field field, int count) {
        var usages = SubgraphWalker.INSTANCE.flattenAST(record, node -> false).stream().filter(Reference.class::isInstance).map(Reference.class::cast)
                .filter(usage -> "VALUE".equals(usage.getName().getLocalName())).toList();
        assertEquals(count, usages.size());
        for (var usage : usages) {
            assertSame(field, usage.getRefersTo());
            assertTrue(field.getUsages().stream().anyMatch(registered -> registered == usage));
        }
        return usages;
    }

    @ParameterizedTest
    @ValueSource(strings = {"Optional.of", "java.util.Optional.of", "of"})
    void optionalFactoryRemovalPreservesTheArgumentRegardlessOfQualification(String factory) throws Exception {
        var graph = translate("""
                import java.util.Optional;
                import static java.util.Optional.of;
                class Example {
                    static Optional<String> test(String value) {
                        return %s(value.trim());
                    }
                }
                """.formatted(factory), removeOptionalOfCall);
        var function = testFunction(graph);

        assertEquals(List.of("value.trim()"), callsIn(function));
        assertEogIntegrity(function);
    }

    @Test
    void optionalFactoryRemovalKeepsOtherMethods() throws Exception {
        var graph = translate("""
                import java.util.Optional;
                class Example {
                    static void of(String value) {}
                    static void test(String value) {
                        Example.of(value);
                        Optional.ofNullable(value);
                    }
                }
                """, removeOptionalOfCall);

        assertEquals(2, callsIn(testFunction(graph)).size());
    }

    @ParameterizedTest
    @ValueSource(strings = {"class Example { static void test() { Optional.of(1); } } class Optional { static void of(int value) {} }",
            "import java.util.OptionalBox; class Example { static void test(OptionalBox box) { box.get(); } }"})
    void optionalRemovalKeepsCallsOfOtherClasses(String source) throws Exception {
        var graph = translate(source, removeOptionalOfCall, removeOptionalGetCall);

        assertEquals(1, callsIn(testFunction(graph)).size());
    }

    @ParameterizedTest
    @ValueSource(strings = {"&&", "||"})
    void optionalRemovalPreservesShortCircuitBranches(String operator) throws Exception {
        var expression = assertBranches(
                "import java.util.Optional; class Example { static boolean test(Optional<Boolean> first, boolean second) { return first.get() "
                        + operator + " second; } }",
                operator, removeOptionalGetCall);
        assertInstanceOf(Reference.class, expression.getLhs());
    }

    @Test
    void optionalRemovalAlsoReplacesAThrownValue() throws Exception {
        var graph = translate("""
                import java.util.Optional;
                class Example {
                    static void test(Optional<RuntimeException> wrapped) { throw wrapped.get(); }
                }
                """, removeOptionalGetCall);
        var function = testFunction(graph);

        var thrown = SubgraphWalker.INSTANCE.flattenAST(function, node -> false).stream().filter(Throw.class::isInstance).map(Throw.class::cast)
                .findFirst().orElseThrow();
        var replacement = assertInstanceOf(Reference.class, thrown.getException());
        assertEquals("wrapped", replacement.getName().getLocalName());
        assertSame(thrown, replacement.getAstParent());
        assertFalse(callsIn(function).stream().anyMatch(code -> code.startsWith("wrapped.get")));
        assertTrue(reachableFromEntry(function).contains(replacement), "The replacement must lie on the EOG path to the throw");
    }

    @ParameterizedTest
    @ValueSource(strings = {"while(q) {}", "do {} while(q);"})
    void removingAnInnerLoopKeepsTheOuterBranch(String loop) throws Exception {
        var graph = translate("class Example { static void test(boolean p, boolean q) { if(p) { " + loop + " } int x = 1; } }");
        var function = testFunction(graph);
        var outer = SubgraphWalker.INSTANCE.flattenAST(function, node -> false).stream().filter(IfElse.class::isInstance).map(IfElse.class::cast)
                .findFirst().orElseThrow();
        var condition = outer.getCondition();
        var parent = (Block) outer.getThenStatement();
        var removed = parent.getStatements().getFirst();
        var notTaken = condition.getNextEOGEdges().stream().filter(edge -> Boolean.FALSE.equals(edge.getBranch())).findFirst().orElseThrow();
        var continuation = outer.getNextEOGEdges().getFirst();
        var followingStatement = continuation.getEnd();

        try (var context = new GraphMutationContext()) {
            RemoveOperation.apply(parent, removed, new CpgNthEdge<>(BLOCK__STATEMENTS, 0), true, context);
        }

        assertTrue(parent.getStatements().isEmpty());
        assertTrue(function.getNextEOG().stream().anyMatch(node -> node == condition));
        assertEquals(2, condition.getNextEOGEdges().size());
        var branches = condition.getNextEOGEdges();
        assertSame(notTaken, branches.stream().filter(edge -> Boolean.FALSE.equals(edge.getBranch())).findFirst().orElseThrow());
        assertSame(outer, notTaken.getEnd());
        var taken = branches.stream().filter(edge -> Boolean.TRUE.equals(edge.getBranch())).findFirst().orElseThrow();
        assertSame(parent, taken.getEnd());
        assertEquals(1, parent.getNextEOGEdges().size());
        assertSame(outer, parent.getNextEOGEdges().getFirst().getEnd());
        assertEquals(1, outer.getNextEOGEdges().size());
        assertSame(continuation, outer.getNextEOGEdges().getFirst());
        assertSame(followingStatement, continuation.getEnd());
        assertEogIntegrity(function);
    }

    @Test
    void insertingAThrowingBranchKeepsItsExceptionalExit() throws Exception {
        var graph = translate("""
                class Example {
                    void test(boolean fail) {
                        try {
                            first();
                            if (fail) throw new IllegalStateException();
                            next();
                        } catch (IllegalStateException ex) {
                            caught();
                        }
                    }
                    void first() {}
                    void next() {}
                    void caught() {}
                }
                """);
        var nodes = SubgraphWalker.INSTANCE.flattenAST(testFunction(graph), node -> false);
        var throwing = nodes.stream().filter(Throw.class::isInstance).map(Throw.class::cast).findFirst().orElseThrow();
        var branch = nodes.stream().filter(IfElse.class::isInstance).map(IfElse.class::cast).findFirst().orElseThrow();
        var destination = nodes.stream().filter(Call.class::isInstance).filter(node -> "first();".equals(node.getCode())).findFirst().orElseThrow();
        var destinationEntry = TransformationUtil.getEntry(destination);
        var exceptionalExit = throwing.getNextEOGEdges().stream().filter(edge -> edge.getEnd() instanceof CatchClause).findFirst().orElseThrow();

        try (var context = new GraphMutationContext()) {
            TransformationUtil.insertBefore(branch, destination, context);
        }

        assertTrue(throwing.getNextEOGEdges().stream().anyMatch(edge -> edge == exceptionalExit));
        assertTrue(exceptionalExit.getEnd().getPrevEOGEdges().stream().anyMatch(edge -> edge == exceptionalExit));
        assertFalse(throwing.getNextEOGEdges().stream().anyMatch(edge -> edge.getEnd() == destinationEntry));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void optionalRemovalPreservesTheJoinAfterAnIf(boolean reorder) throws Exception {
        var graph = translate("""
                import java.util.Optional;
                class Example {
                    static boolean test(boolean condition, Optional<Boolean> wrapped) {
                        if (condition) { System.out.println("then"); }
                        return wrapped.get();
                    }
                }
                """, reorder, removeOptionalGetCall);
        var function = testFunction(graph);
        var nodes = SubgraphWalker.INSTANCE.flattenAST(function, node -> false);
        var conditional = nodes.stream().filter(IfElse.class::isInstance).map(IfElse.class::cast).findFirst().orElseThrow();
        var returned = nodes.stream().filter(Return.class::isInstance).map(Return.class::cast).findFirst().orElseThrow();
        var value = assertInstanceOf(Reference.class, returned.getReturnValue());
        var condition = conditional.getCondition();
        var thenEntry = TransformationUtil.getEntry(conditional.getThenStatement());
        var thenExit = TransformationUtil.getEogBorders(conditional.getThenStatement()).getExits().getFirst();

        assertTrue(condition.getNextEOGEdges().stream().anyMatch(edge -> Boolean.TRUE.equals(edge.getBranch()) && edge.getEnd() == thenEntry));
        var incoming = conditional.getPrevEOGEdges();
        assertEquals(2, incoming.size());
        assertTrue(incoming.stream().anyMatch(edge -> edge.getStart() == condition && Boolean.FALSE.equals(edge.getBranch())));
        assertTrue(incoming.stream().anyMatch(edge -> edge.getStart() == thenExit));

        assertEquals("wrapped", value.getName().getLocalName());
        assertEquals(1, conditional.getNextEOGEdges().size());
        var continuation = conditional.getNextEOGEdges().getFirst();
        assertSame(value, continuation.getEnd());
        assertEquals(1, value.getPrevEOGEdges().size());
        assertSame(continuation, value.getPrevEOGEdges().getFirst());
        assertTrue(value.getNextEOGEdges().stream().anyMatch(edge -> edge.getEnd() == returned));
        assertEogIntegrity(function);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "if (condition) { System.out.println(\"then\"); }",
            "if (condition) { System.out.println(\"then\"); } else { System.out.println(\"else\"); }"})
    void convertedLoopsPreserveStatementsAndJoinsDuringDfgNormalization(String precedingStatement) throws Exception {
        String source = """
                class Example {
                    static void test(boolean condition, int limit) {
                        %s
                        for (int index = 0; index < limit; index++) { System.out.println("loop"); }
                        System.out.println("after");
                    }
                }
                """.formatted(precedingStatement);
        var before = testFunction(translate(source, false, forStatementToWhileStatement));
        var after = testFunction(translate(source, true, forStatementToWhileStatement));
        var nodes = SubgraphWalker.INSTANCE.flattenAST(after, node -> false);
        var loop = nodes.stream().filter(While.class::isInstance).map(While.class::cast).findFirst().orElseThrow();
        var surrounding = nodes.stream().filter(Block.class::isInstance).map(Block.class::cast)
                .filter(block -> block.getStatements().stream().anyMatch(statement -> statement == loop)).findFirst().orElseThrow();
        var initialization = surrounding.getStatements().stream().filter(DeclarationStatement.class::isInstance).findFirst().orElseThrow();

        assertEquals(callsIn(before), callsIn(after));
        assertEogIntegrity(before);
        assertFalse(nodes.stream().anyMatch(For.class::isInstance));
        assertEogIntegrity(after);
        assertTrue(surrounding.getStatements().indexOf(initialization) < surrounding.getStatements().indexOf(loop),
                "The loop initializer must remain before the converted loop");
        var condition = assertInstanceOf(BinaryOperator.class, loop.getCondition());
        assertTrue(initialization.getNextDFG().stream().anyMatch(node -> node == loop),
                "The initializer must remain a dependency of the converted loop");
        assertTrue(TransformationUtil.isEogSuccessor(initialization, TransformationUtil.getEntry(condition)));
    }

    static Stream<Arguments> accumulatorLoops() {
        String conditionalFor = "int total = 0; System.out.println(\"before\"); "
                + "for (int index = limit; index > 0; index--) { int next = total + index; "
                + "if (index % 2 == 0) { total = next; System.out.println(index); } } System.out.println(\"after\"); return total;";
        return Stream.of(
                Arguments.of(
                        "int total = 0; int index = limit; "
                                + "while (index > 0) { int next = total + index; if (index % 2 == 0) { total = next; } index--; } return total;",
                        false),
                Arguments.of("int total = 0; System.out.println(\"before\"); int index = limit; "
                        + "while (index > 0) { int next = total + index; if (index % 2 == 0) { total = next; } index--; System.out.println(index); } "
                        + "System.out.println(\"after\"); return total;", false),
                Arguments.of(conditionalFor, false), Arguments.of(conditionalFor, true));
    }

    @ParameterizedTest
    @MethodSource("accumulatorLoops")
    void dfgNormalizationPreservesAccumulatorLoops(String statements, boolean convertLoop) throws Exception {
        String source = "class Example { static int test(int limit) { " + statements + " } }";
        GraphTransformation[] transformations = convertLoop ? new GraphTransformation[] {forStatementToWhileStatement} : new GraphTransformation[0];
        var before = testFunction(translate(source, false, transformations));
        var after = testFunction(translate(source, true, transformations));
        var beforeNodes = SubgraphWalker.INSTANCE.flattenAST(before, node -> false);
        var afterNodes = SubgraphWalker.INSTANCE.flattenAST(after, node -> false);

        assertEquals(beforeNodes.stream().map(node -> node.getClass().getSimpleName() + ":" + node.getCode()).sorted().toList(),
                afterNodes.stream().map(node -> node.getClass().getSimpleName() + ":" + node.getCode()).sorted().toList());
        assertEquals(callsIn(before), callsIn(after));
        assertEogIntegrity(after);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void dfgNormalizationPreservesConditionalAccumulatorCounter(boolean convertLoop) throws Exception {
        String source = """
                class Example {
                    static int test(int limit) {
                        int total = 0;
                        System.out.println("before");
                        for (int index = limit; index > 0; index--) {
                            if (index % 2 == 0) { total += index; }
                        }
                        System.out.println("after");
                        return total;
                    }
                }
                """;
        GraphTransformation[] transformations = convertLoop ? new GraphTransformation[] {forStatementToWhileStatement} : new GraphTransformation[0];
        var before = testFunction(translate(source, false, transformations));
        var after = testFunction(translate(source, true, transformations));
        for (var function : List.of(before, after)) {
            var nodes = SubgraphWalker.INSTANCE.flattenAST(function, node -> false);
            var counters = nodes.stream().filter(Variable.class::isInstance).map(Variable.class::cast)
                    .filter(declaration -> "index".equals(declaration.getName().getLocalName())).toList();
            assertEquals(1, counters.size(), "The loop counter declaration must survive");
            var counter = counters.getFirst();
            var initializer = assertInstanceOf(Reference.class, counter.getInitializer());
            assertSame(function.getParameters().getFirst(), initializer.getRefersTo());
            assertTrue(nodes.stream().anyMatch(node -> node instanceof UnaryOperator operator && "--".equals(operator.getOperatorCode())),
                    "The counter update must survive even without an effectful call in the loop body");
            var references = nodes.stream().filter(Reference.class::isInstance).map(Reference.class::cast)
                    .filter(reference -> "index".equals(reference.getName().getLocalName())).toList();
            assertEquals(4, references.size(), "The condition, guard, accumulator and update must retain their counter reads");
            references.forEach(reference -> assertSame(counter, reference.getRefersTo(), "Every counter read must bind to the actual initializer"));
            assertEogIntegrity(function);
        }
        assertEquals(callsIn(before), callsIn(after));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void dfgNormalizationKeepsALoopThatPrecedesAnAlreadySortedLoop(boolean allNormalizations) throws Exception {
        // Sorting the second loop's body moves its declarations; the first loop must then still have an EOG entry.
        String source = """
                import java.util.*;
                class Example {
                    ArrayList<Integer> gr[];
                    long a[][];
                    long dp[][];
                    void test(int u, int pa) {
                        if (gr[u].size() == 1) {
                            dp[u][0] = dp[u][1] = 0L;
                        }
                        for (int ch : gr[u]) {
                            if (ch == pa) continue;
                            test(ch, u);
                        }
                        for (int ch : gr[u]) {
                            if (ch == pa) continue;
                            long ans1 = 0;
                            long ans2 = 0;
                            ans1 = Math.max(dp[ch][0] + Math.abs(a[u][0] - a[ch][0]), dp[ch][1] + Math.abs(a[u][0] - a[u][1]));
                            dp[u][0] += ans1;
                            ans1 = Math.max(dp[ch][0] + Math.abs(a[u][1] - a[ch][0]), dp[ch][1] + Math.abs(a[u][1] - a[u][1]));
                            dp[u][1] += ans2;
                        }
                    }
                }
                """;
        GraphTransformation[] transformations = allNormalizations ? new JavaCpgLanguage().allTransformations() : new GraphTransformation[0];
        var before = testFunction(translate(source, false, transformations));
        var after = testFunction(translate(source, true, transformations));

        assertEquals(nodeSignatures(before), nodeSignatures(after));
        assertEquals(callsIn(before), callsIn(after));
        assertEogIntegrity(after);

        var loops = ((Block) after.getBody()).getStatements().stream().filter(ForEach.class::isInstance).toList();
        assertEquals(2, loops.size());
        assertTrue(
                SubgraphWalker.INSTANCE.flattenAST(loops.getFirst(), node -> false).stream()
                        .anyMatch(node -> node instanceof Call call && "test".equals(call.getName().getLocalName())),
                "The recursive loop must stay before the accumulating loop");
        for (var loop : loops) {
            assertEquals(1, TransformationUtil.getEogBorders(loop).getEntries().size(), () -> "Expected one EOG entry for " + loop.getCode());
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void dfgNormalizationKeepsEveryLoopConnectedWhenLoopsChangePlace(boolean allNormalizations) throws Exception {
        // Each loop's counter declaration moves next to its loop, so statements move into the places other statements left.
        String source = """
                import java.util.Arrays;
                class Example {
                    int test(String[] words) {
                        int[][] arr = new int[5][words.length];
                        int i = 0;
                        for (String s : words) {
                            arr[0][i] = s.length();
                            i++;
                        }
                        int[] ans = new int[5];
                        int m = 0;
                        for (int[] ar : arr) {
                            ans[m] = ar.length;
                            m++;
                        }
                        return Arrays.stream(ans).max().getAsInt();
                    }
                }
                """;
        GraphTransformation[] transformations = allNormalizations ? new JavaCpgLanguage().allTransformations() : new GraphTransformation[0];
        var before = testFunction(translate(source, false, transformations));
        var after = testFunction(translate(source, true, transformations));

        assertEquals(nodeSignatures(before), nodeSignatures(after));
        assertEquals(callsIn(before), callsIn(after));
        assertEogIntegrity(after);
        for (var loop : nodesOf(after, ForEach.class)) {
            assertEquals(1, TransformationUtil.getEogBorders(loop).getEntries().size(), () -> "Expected one EOG entry for " + loop.getCode());
        }
    }

    @Test
    void dfgNormalizationKeepsTheReturnsAfterAnEmptyLoopReachable() throws Exception {
        var function = testFunction(translate("""
                class Example {
                    static class Node {
                        Node next;
                        int value;
                    }
                    Node first;
                    int test(int index) {
                        Node node;
                        int i;
                        for (i = 0, node = first; i < index && node != null; i++, node = node.next);
                        if (node == null) {
                            return -1;
                        } else
                            return node.value;
                    }
                }
                """, true));

        var reachable = reachableFromEntry(function);
        var returns = nodesOf(function, Return.class).stream().filter(statement -> statement.getLocation() != null).toList();
        assertEquals(2, returns.size());
        assertTrue(reachable.containsAll(returns), "Both explicit returns must stay reachable");
    }

    @Test
    void dfgNormalizationKeepsBranchLabelsOfAReorderedNestedBlock() throws Exception {
        // The independent call moves to the front of the then block, so the edge entering that block is retargeted.
        var function = testFunction(translate("""
                class Example {
                    static int test(int[] values) {
                        int total = 0;
                        for (int value : values) {
                            if (value > 0) {
                                int doubled = value * 2;
                                System.out.println(value);
                                total += doubled;
                            } else {
                                total -= value;
                            }
                        }
                        return total;
                    }
                }
                """, true));
        assertEogIntegrity(function);

        var ifElse = nodesOf(function, IfElse.class).getFirst();
        var thenBlock = (Block) ifElse.getThenStatement();
        assertInstanceOf(Call.class, thenBlock.getStatements().getFirst(), "The call should have been scheduled first");
        for (boolean branch : new boolean[] {true, false}) {
            AstNode target = branch ? thenBlock.getStatements().getFirst() : ((Block) ifElse.getElseStatement()).getStatements().getFirst();
            var labeled = ifElse.getCondition().getNextEOGEdges().stream().filter(edge -> Boolean.valueOf(branch).equals(edge.getBranch())).toList();
            assertEquals(1, labeled.size());
            assertSame(TransformationUtil.getEntry(target), labeled.getFirst().getEnd());
        }
    }

    static Stream<Arguments> blockEndingJumps() {
        // Before a throw, only an effect that outlives it matters, so that case writes a field instead of the local.
        return Stream.of(Arguments.of("found = value;", "break;", Break.class), Arguments.of("found = value;", "continue;", Continue.class),
                Arguments.of("last = value;", "throw new IllegalStateException();", Throw.class));
    }

    @ParameterizedTest
    @MethodSource("blockEndingJumps")
    void dfgNormalizationKeepsAJumpAfterTheStatementsOfItsBlock(String statement, String jump, Class<? extends Node> jumpType) throws Exception {
        // The local assignment is needed but not essential, so it ranks after the essential jump unless jumps are kept last.
        String source = """
                class Example {
                    static int last;
                    static int test(int[] values) {
                        int found = 0;
                        for (int value : values) {
                            if (value < 0) {
                                %s
                                %s
                            }
                        }
                        return found;
                    }
                }
                """.formatted(statement, jump);
        var function = testFunction(translate(source, true));
        assertEogIntegrity(function);

        var thenBlock = (Block) nodesOf(function, IfElse.class).getFirst().getThenStatement();
        var statements = thenBlock.getStatements();
        assertEquals(2, statements.size());
        assertInstanceOf(Assign.class, statements.getFirst());
        assertInstanceOf(jumpType, statements.getLast());
        assertTrue(reachableFromEntry(function).contains(statements.getFirst()), "The assignment before the jump must stay reachable");
    }

    @Test
    void dfgNormalizationRanksAStatementThatContainsAJumpLikeOtherStatements() throws Exception {
        // `if (...) break;` can complete normally, so it must not be moved behind the statement that follows it.
        var function = testFunction(translate("""
                class Example {
                    static int test(int[] values) {
                        int total = 0;
                        for (int value : values) {
                            if (value < 0) break;
                            total += value;
                        }
                        return total;
                    }
                }
                """, true));
        assertEogIntegrity(function);

        var body = (Block) nodesOf(function, ForEach.class).getFirst().getStatement();
        assertInstanceOf(IfElse.class, body.getStatements().getFirst());
        assertEquals("total += value;", body.getStatements().getLast().getCode());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void convertedLoopsPreserveShadowingAndNestedScopes(boolean reorder) throws Exception {
        var graph = translate("""
                class Example {
                    static int index = -1;
                    static int test(int limit) {
                        int total = 0;
                        for (int index = limit; index > 0; index--) {
                            { int contribution = index; total += contribution; }
                        }
                        for (int index = limit; index > 0; index--) { total += index; }
                        return total + index;
                    }
                }
                """, reorder, forStatementToWhileStatement);
        var function = testFunction(graph);
        var nodes = SubgraphWalker.INSTANCE.flattenAST(function, node -> false);
        var loops = nodes.stream().filter(While.class::isInstance).map(While.class::cast).toList();
        assertEquals(2, loops.size());
        Set<Node> counters = Collections.newSetFromMap(new IdentityHashMap<>());
        for (var loop : loops) {
            var condition = SubgraphWalker.INSTANCE.flattenAST(loop.getCondition(), node -> false).stream().filter(Reference.class::isInstance)
                    .map(Reference.class::cast).filter(reference -> "index".equals(reference.getName().getLocalName())).findFirst().orElseThrow();
            var counter = assertInstanceOf(Variable.class, condition.getRefersTo());
            assertTrue(counters.add(counter), "Sibling loops must have distinct counter declarations");
            assertTrue(nodes.stream().anyMatch(node -> node == counter));
            SubgraphWalker.INSTANCE.flattenAST(loop, node -> false).stream().filter(Reference.class::isInstance).map(Reference.class::cast)
                    .filter(reference -> "index".equals(reference.getName().getLocalName()))
                    .forEach(reference -> assertSame(counter, reference.getRefersTo()));
        }
        var contribution = nodes.stream().filter(Variable.class::isInstance).map(Variable.class::cast)
                .filter(declaration -> "contribution".equals(declaration.getName().getLocalName())).findFirst().orElseThrow();
        nodes.stream().filter(Reference.class::isInstance).map(Reference.class::cast)
                .filter(reference -> "contribution".equals(reference.getName().getLocalName()))
                .forEach(reference -> assertSame(contribution, reference.getRefersTo(), "Nested block bindings must remain intact"));
        var field = SubgraphWalker.INSTANCE.flattenAST(graph, node -> false).stream().filter(Field.class::isInstance).map(Field.class::cast)
                .filter(declaration -> "index".equals(declaration.getName().getLocalName())).findFirst().orElseThrow();
        var returned = nodes.stream().filter(Return.class::isInstance).map(Return.class::cast).findFirst().orElseThrow();
        var fieldReference = SubgraphWalker.INSTANCE.flattenAST(returned, node -> false).stream().filter(Reference.class::isInstance)
                .map(Reference.class::cast).filter(reference -> "index".equals(reference.getName().getLocalName())).findFirst().orElseThrow();
        assertSame(field, fieldReference.getRefersTo(), "Loop counters must not leak into the enclosing scope");
        assertEogIntegrity(function);
    }

    @ParameterizedTest
    @ValueSource(strings = {"assert checked > 0;", "assert checked > 0 : detail;", "assert System.nanoTime() > checked : System.nanoTime() + detail;",
            "assert checked > 0 : input > 0 ? detail : 0;", "assert checked > 0 : input > 0 && detail > 0;"})
    void dfgNormalizationPreservesAssertionsAndTheirDependencies(String assertion) throws Exception {
        String source = """
                class Example {
                    static void test(int input) {
                        int checked = input + 1;
                        int detail = input + 2;
                        %s
                        System.out.println("after");
                    }
                }
                """.formatted(assertion);
        var before = testFunction(translate(source));
        var after = testFunction(translate(source, true));
        var nodes = SubgraphWalker.INSTANCE.flattenAST(after, node -> false);
        var retained = nodes.stream().filter(Assert.class::isInstance).map(Assert.class::cast).findFirst().orElseThrow();
        var body = assertInstanceOf(Block.class, after.getBody());

        assertEquals(callsIn(before), callsIn(after));
        for (String name : assertion.contains("detail") ? List.of("checked", "detail") : List.of("checked")) {
            var reference = SubgraphWalker.INSTANCE.flattenAST(retained, node -> false).stream().filter(Reference.class::isInstance)
                    .map(Reference.class::cast).filter(candidate -> name.equals(candidate.getName().getLocalName())).findFirst().orElseThrow();
            var declaration = assertInstanceOf(Variable.class, reference.getRefersTo());
            assertTrue(nodes.stream().anyMatch(candidate -> candidate == declaration), () -> "Missing assertion dependency: " + name);
            var definition = body.getStatements().stream().filter(DeclarationStatement.class::isInstance).map(DeclarationStatement.class::cast)
                    .filter(statement -> statement.getDeclarations().contains(declaration)).findFirst().orElseThrow();
            assertTrue(body.getStatements().indexOf(definition) < body.getStatements().indexOf(retained));
        }
        assertEogIntegrity(after);
    }

    @ParameterizedTest
    @ValueSource(strings = {"if (condition) { assert true; } else { System.out.println(1); }",
            "if (condition) { System.out.println(1); } else { assert true; }", "while (System.nanoTime() > 0) { assert true; }"})
    void assertionRemovalAllowsDfgNormalizationOfEmptyBranches(String statement) throws Exception {
        String source = "class Example { static void test(boolean condition) { " + statement + " } }";
        var before = testFunction(translate(source, false, removeAssertion));
        var after = testFunction(translate(source, true, removeAssertion));

        assertFalse(SubgraphWalker.INSTANCE.flattenAST(after, node -> false).stream().anyMatch(Assert.class::isInstance));
        assertEquals(callsIn(before), callsIn(after));
        assertEogIntegrity(after);
    }

    private TranslationResult translate(String source, GraphTransformation... transformations) throws Exception {
        return translate(source, false, transformations);
    }

    private TranslationResult translate(String source, boolean reorder, GraphTransformation... transformations) throws Exception {
        Path file = directory.resolve("Example.java");
        Files.writeString(file, source);
        var adapter = new CpgAdapter(transformations);
        adapter.setReorderingEnabled(reorder);
        return adapter.translate(Set.of(file));
    }

    private static Function testFunction(TranslationResult graph) {
        return SubgraphWalker.INSTANCE.flattenAST(graph, node -> false).stream().filter(Function.class::isInstance).map(Function.class::cast)
                .filter(function -> "test".equals(function.getName().getLocalName())).findFirst().orElseThrow();
    }

    private static List<String> callsIn(Function function) {
        return SubgraphWalker.INSTANCE.flattenAST(function, node -> false).stream().filter(Call.class::isInstance).map(Node::getCode).toList();
    }

    private static List<String> nodeSignatures(Function function) {
        return SubgraphWalker.INSTANCE.flattenAST(function, node -> false).stream()
                .map(node -> node.getClass().getSimpleName() + ":" + node.getCode()).sorted().toList();
    }

    private static <T extends Node> List<T> nodesOf(Function function, Class<T> type) {
        return SubgraphWalker.INSTANCE.flattenAST(function, node -> false).stream().filter(type::isInstance).map(type::cast).toList();
    }

    private static Set<Node> reachableFromEntry(Function function) {
        Set<Node> reachable = Collections.newSetFromMap(new IdentityHashMap<>());
        var pending = new ArrayDeque<Node>();
        pending.add(function);
        while (!pending.isEmpty()) {
            Node node = pending.removeFirst();
            if (reachable.add(node)) {
                pending.addAll(node.getNextEOG());
            }
        }
        return reachable;
    }

    private static void assertEogIntegrity(Function function) {
        List<AstNode> nodes = SubgraphWalker.INSTANCE.flattenAST(function, node -> false);
        Set<Node> astNodes = Collections.newSetFromMap(new IdentityHashMap<>());
        astNodes.addAll(nodes);
        Set<Node> reachable = reachableFromEntry(function);

        for (Node node : nodes) {
            for (var edge : node.getNextEOGEdges()) {
                assertSame(node, edge.getStart());
                assertTrue(astNodes.contains(edge.getEnd()));
                assertTrue(edge.getEnd().getPrevEOGEdges().stream().anyMatch(incoming -> incoming == edge));
            }
            for (var edge : node.getPrevEOGEdges()) {
                assertSame(node, edge.getEnd());
                assertTrue(astNodes.contains(edge.getStart()));
                assertTrue(edge.getStart().getNextEOGEdges().stream().anyMatch(outgoing -> outgoing == edge));
            }
            if (node instanceof Call || node instanceof Return) {
                assertTrue(reachable.contains(node), () -> "Unreachable from the function's EOG entry: " + node.getCode());
            }
        }
    }

    private BinaryOperator assertBranches(String source, String operator, GraphTransformation transformation) throws Exception {
        var graph = translate(source, transformation);
        var expression = SubgraphWalker.INSTANCE.flattenAST(graph, node -> false).stream().filter(BinaryOperator.class::isInstance)
                .map(BinaryOperator.class::cast).filter(binary -> operator.equals(binary.getOperatorCode())).findFirst().orElseThrow();
        var edges = expression.getLhs().getNextEOGEdges();
        var rightEntry = TransformationUtil.getEntry(expression.getRhs());

        assertEquals(1, expression.getRhs().getNextEOGEdges().size());
        assertSame(expression, expression.getRhs().getNextEOGEdges().getFirst().getEnd());
        assertEquals(2, edges.size());
        for (boolean branch : new boolean[] {false, true}) {
            var edge = edges.stream().filter(candidate -> Boolean.valueOf(branch).equals(candidate.getBranch())).findFirst().orElseThrow();
            boolean evaluatesRight = branch == operator.equals("&&");
            assertSame(evaluatesRight ? rightEntry : expression, edge.getEnd());
            assertSame(expression.getLhs(), edge.getStart());
            assertTrue(edge.getEnd().getPrevEOGEdges().stream().anyMatch(incoming -> incoming == edge));
        }
        return expression;
    }

    private void instantiate(GraphTransformation transformation, TranslationContext ctx) {
        GraphPattern sourcePattern = transformation.sourcePattern();
        List<Match> maybeMatch = detector.getMatches(sourcePattern);

        assertFalse(maybeMatch.isEmpty());
        Match match = maybeMatch.getFirst();

        try (var mutationContext = new GraphMutationContext()) {
            transformation.apply(match, ctx, mutationContext);
        }
    }

}
