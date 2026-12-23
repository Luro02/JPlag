package de.jplag.java_cpg;

import static de.jplag.SharedTokenType.FILE_END;
import static de.jplag.java_cpg.CpgNormalization.DFG_NORMALIZATION;
import static de.jplag.java_cpg.token.CpgTokenType.ASSERT_STATEMENT;
import static de.jplag.java_cpg.token.CpgTokenType.ASSIGNMENT;
import static de.jplag.java_cpg.token.CpgTokenType.ENUM_ELEMENT;
import static de.jplag.java_cpg.token.CpgTokenType.FOR_STATEMENT;
import static de.jplag.java_cpg.token.CpgTokenType.METHOD_CALL;
import static de.jplag.java_cpg.token.CpgTokenType.NEW_ARRAY;
import static de.jplag.java_cpg.token.CpgTokenType.RECORD_DECL_BEGIN;
import static de.jplag.java_cpg.token.CpgTokenType.VARIABLE_DECL;
import static de.jplag.java_cpg.token.CpgTokenType.WHILE_STATEMENT;
import static de.jplag.java_cpg.transformation.TransformationRepository.forStatementToWhileStatement;
import static de.jplag.java_cpg.transformation.TransformationRepository.ifWithNegatedConditionResolution;
import static de.jplag.java_cpg.transformation.TransformationRepository.inlineSingleUseVariable;
import static de.jplag.java_cpg.transformation.TransformationRepository.removeAssertion;
import static de.jplag.java_cpg.transformation.TransformationRepository.removeEmptyRecord;
import static de.jplag.java_cpg.transformation.TransformationRepository.removeImplicitStandardConstructor;
import static de.jplag.java_cpg.transformation.TransformationRepository.removeUnsupportedMethod;
import static de.jplag.java_cpg.transformation.TransformationRepository.wrapThenStatement;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executors;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.jplag.TokenType;
import de.jplag.java_cpg.passes.TransformationPassConfiguration;
import de.jplag.java_cpg.transformation.GraphTransformation.ExecutionPhase;
import de.jplag.java_cpg.transformation.operations.GraphMutationContext;

class TransformationConfigurationTest {
    @TempDir
    private Path directory;

    private Path source(String name, String method) throws Exception {
        Path path = directory.resolve(name + ".java");
        Files.writeString(path, "class " + name + " { " + method + " }");
        return path;
    }

    private List<TokenType> tokens(JavaCpgLanguage language, Path source, boolean normalize) throws Exception {
        return tokens(language, Set.of(source), normalize);
    }

    private List<TokenType> tokens(JavaCpgLanguage language, Set<Path> sources, boolean normalize) throws Exception {
        return language.parse(sources, normalize).stream().map(token -> token.getType()).toList();
    }

    private Path loop() throws Exception {
        return source("Loop", "static int sum(int[] a) { int sum=0; for(int i=0;i<a.length;i++) { sum+=a[i]; } return sum; }");
    }

    @Test
    void normalizationSelectionDoesNotDependOnPreviousParses() throws Exception {
        Path file = loop();
        var language = new JavaCpgLanguage();
        var normalized = tokens(new JavaCpgLanguage(), file, true);
        var plain = tokens(new JavaCpgLanguage(), file, false);
        assertFalse(normalized.equals(plain), "Fixture must expose loop conversion");
        assertEquals(normalized, tokens(language, file, true));
        assertEquals(plain, tokens(language, file, false));
        assertEquals(normalized, tokens(language, file, true));
        var initiallyPlain = new JavaCpgLanguage();
        assertEquals(plain, tokens(initiallyPlain, file, false));
        assertEquals(normalized, tokens(initiallyPlain, file, true));
    }

    @Test
    void constructingAndConfiguringOtherInstancesDoesNotChangeSelection() throws Exception {
        Path file = loop();
        var first = new JavaCpgLanguage();
        first.resetTransformations();
        var obligatoryOnly = tokens(first, file, true);
        var second = new JavaCpgLanguage();
        var allRules = tokens(second, file, true);
        assertFalse(obligatoryOnly.equals(allRules));
        assertEquals(obligatoryOnly, tokens(first, file, true));
        first.addTransformation(forStatementToWhileStatement);
        assertEquals(allRules, tokens(first, file, true));
        first.resetTransformations();
        assertEquals(allRules, tokens(second, file, true));
        assertEquals(obligatoryOnly, tokens(first, file, true));
    }

    @Test
    void obligatoryWrappingIsAppliedWithAndWithoutNormalization() throws Exception {
        Path braced = source("Braced", "static int pick(boolean b) { if(b) { return 1; } else { return 2; } }");
        Path bare = source("Bare", "static int pick(boolean b) { if(b) return 1; else return 2; }");
        var language = new JavaCpgLanguage();
        var obligatoryOnly = language.withNormalizations(List.of());
        for (boolean normalize : List.of(true, false)) {
            assertEquals(tokens(language, braced, normalize), tokens(language, bare, normalize));
            assertEquals(tokens(obligatoryOnly, braced, normalize), tokens(obligatoryOnly, bare, normalize));
        }
    }

    @Test
    void selectedNormalizationsAreIndependentOfOtherInstances() throws Exception {
        Path file = loop();
        var original = new JavaCpgLanguage();
        var loopConversion = original.withNormalizations(List.of(forStatementToWhileStatement));
        var obligatoryOnly = loopConversion.withNormalizations(List.of());

        assertTrue(tokens(original, file, true).contains(WHILE_STATEMENT));
        original.resetTransformations();
        assertTrue(tokens(original, file, true).contains(FOR_STATEMENT));
        assertTrue(tokens(loopConversion, file, true).contains(WHILE_STATEMENT));
        assertTrue(tokens(obligatoryOnly, file, true).contains(FOR_STATEMENT));
    }

    @Test
    void normalizationsAreAppliedInTheRequestedOrder() throws Exception {
        Path file = directory.resolve("Unsupported.java");
        Files.writeString(file, "package example; class Unsupported { static void fail() { throw new UnsupportedOperationException(); } }");
        var language = new JavaCpgLanguage();
        var cleanupAfterRemoval = language.withNormalizations(List.of(removeImplicitStandardConstructor, removeUnsupportedMethod, removeEmptyRecord));
        var cleanupBeforeRemoval = language
                .withNormalizations(List.of(removeImplicitStandardConstructor, removeEmptyRecord, removeUnsupportedMethod));

        assertFalse(tokens(cleanupAfterRemoval, file, true).contains(RECORD_DECL_BEGIN));
        assertTrue(tokens(cleanupBeforeRemoval, file, true).contains(RECORD_DECL_BEGIN));
    }

    @Test
    void dfgNormalizationIsSelectableAndRespectsTheNormalizationFlag() throws Exception {
        Path file = source("Unused", "static int value() { int unused = 1; return 2; }");
        var language = new JavaCpgLanguage();
        var obligatoryOnly = language.withNormalizations(List.of());
        var dfgOnly = obligatoryOnly.withNormalizations(List.of(DFG_NORMALIZATION));

        var plain = tokens(obligatoryOnly, file, true);
        assertTrue(plain.contains(VARIABLE_DECL));
        assertFalse(tokens(dfgOnly, file, true).contains(VARIABLE_DECL));
        assertEquals(plain, tokens(dfgOnly, file, false));
    }

    @Test
    void convertedLoopsMatchExplicitWhileLoopsWithDfgNormalization() throws Exception {
        Path forLoop = source("ForLoop", "static void sample(int limit) { "
                + "for (int index = 0; index < limit; index++) { System.out.println(index); } System.out.println(0); }");
        Path whileLoop = source("WhileLoop", "static void sample(int limit) { int index = 0; "
                + "while (index < limit) { System.out.println(index); index++; } System.out.println(0); }");
        var language = new JavaCpgLanguage();
        var conversionOnly = language.withNormalizations(List.of(forStatementToWhileStatement));
        var conversionAndDfg = language.withNormalizations(List.of(forStatementToWhileStatement, DFG_NORMALIZATION));

        assertEquals(tokens(conversionOnly, whileLoop, true), tokens(conversionOnly, forLoop, true));
        assertEquals(tokens(conversionAndDfg, whileLoop, true), tokens(conversionAndDfg, forLoop, true));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void dfgNormalizationKeepsBothConvertedLoopsAndTheirCall(boolean braced) throws Exception {
        String innerLoop = "for (int j = 0; j < limit; j++) System.out.println(j);";
        String body = braced ? "{ " + innerLoop + " }" : innerLoop;
        Path file = source("NestedLoops", "static void sample(int limit) { for (int i = 0; i < limit; i++) " + body + " }");
        var language = new JavaCpgLanguage().withNormalizations(List.of(forStatementToWhileStatement, DFG_NORMALIZATION));

        var loopAndCallTokens = tokens(language, file, true).stream().filter(type -> type == WHILE_STATEMENT || type == METHOD_CALL).toList();
        assertEquals(List.of(WHILE_STATEMENT, WHILE_STATEMENT, METHOD_CALL), loopAndCallTokens);
    }

    @Test
    void dfgNormalizationKeepsEquallyRankedIndependentStatementsInSourceOrder() throws Exception {
        // More than two predecessors, so the call's incoming dataflow edges are not kept in insertion order.
        Path file = source("EqualDeclarations", """
                static void sample() {
                    int first = 1;
                    int second = 2;
                    int third = 3;
                    int fourth = 4;
                    int fifth = 5;
                    int sixth = 6;
                    System.out.println(first + second + third + fourth + fifth + sixth);
                }
                """);
        var language = new JavaCpgLanguage().withNormalizations(List.of(DFG_NORMALIZATION));

        var declarationLines = language.parse(Set.of(file), true).stream().filter(token -> token.getType() == VARIABLE_DECL)
                .map(token -> token.getLine()).toList();
        assertEquals(List.of(2, 3, 4, 5, 6, 7), declarationLines);
    }

    @Test
    void assertionRemovalIsSelectableAndRespectsTheNormalizationFlag() throws Exception {
        Path file = source("Assertions", "static void sample() { int checked = 1; int message = 2; System.out.println(0); "
                + "assert checked > 0; assert checked > 0 : String.valueOf(message); System.out.println(3); }");
        Path withoutAssertions = source("WithoutAssertions",
                "static void sample() { int checked = 1; int message = 2; System.out.println(0); System.out.println(3); }");
        var language = new JavaCpgLanguage();
        var obligatoryOnly = language.withNormalizations(List.of());
        var removalOnly = language.withNormalizations(List.of(removeAssertion));

        assertTrue(language.availableNormalizations().contains(removeAssertion));
        assertEquals(ExecutionPhase.AST_TRANSFORM, removeAssertion.phase());
        var plain = tokens(obligatoryOnly, file, true);
        assertEquals(2, plain.stream().filter(type -> type == ASSERT_STATEMENT).count());
        assertEquals(plain, tokens(removalOnly, file, false));
        var removed = tokens(removalOnly, file, true);
        assertFalse(removed.contains(ASSERT_STATEMENT));
        assertEquals(tokens(obligatoryOnly, withoutAssertions, true), removed);
        assertTrue(removed.contains(VARIABLE_DECL));
    }

    @ParameterizedTest
    @ValueSource(strings = {"for (int once = tick(); again; again = false) { result += once; }",
            "{ int once = tick(); while (again) { result += once; again = false; } }"})
    void singleUseInliningMovesAnInitializerIntoARepeatingLoop(String loop) throws Exception {
        Path file = source("LoopInitializer", """
                static int calls;
                static int tick() { return ++calls; }
                static int sample(boolean again) {
                    int result = 0;
                    %s
                    { int once = 2; result += once; }
                    return result;
                }
                """.formatted(loop));
        var language = new JavaCpgLanguage().withNormalizations(List.of(forStatementToWhileStatement, inlineSingleUseVariable));

        // Accepted behaviour: the call moves into the loop body, so it is evaluated once per iteration.
        var declarationsLoopAndCall = tokens(language, file, true).stream()
                .filter(type -> type == VARIABLE_DECL || type == WHILE_STATEMENT || type == METHOD_CALL).toList();
        assertEquals(List.of(VARIABLE_DECL, WHILE_STATEMENT, METHOD_CALL), declarationsLoopAndCall);
    }

    @ParameterizedTest
    @ValueSource(strings = {"for (int index = value; index > 0; index--) { System.out.println(index); }",
            "for (int item : values(value)) { System.out.println(item); }"})
    void singleUseInliningWorksInLoopSetup(String loop) throws Exception {
        Path file = source("LoopSetup", """
                static int[] values(int value) { return new int[] { value }; }
                static void sample() { int value = 1; %s }
                """.formatted(loop));
        var language = new JavaCpgLanguage().withNormalizations(List.of(inlineSingleUseVariable));

        assertEquals(2, tokens(language, file, false).stream().filter(type -> type == VARIABLE_DECL).count());
        assertEquals(1, tokens(language, file, true).stream().filter(type -> type == VARIABLE_DECL).count());
    }

    @Test
    void singleUseInliningStillWorksWithinAnIteration() throws Exception {
        Path file = source("SameIteration", "static void sample(boolean again) { while (again) { int once = 1; System.out.println(once); } }");
        var language = new JavaCpgLanguage().withNormalizations(List.of(inlineSingleUseVariable));

        assertTrue(tokens(language, file, false).contains(VARIABLE_DECL));
        assertFalse(tokens(language, file, true).contains(VARIABLE_DECL));
    }

    @Test
    void assertionRemovalPrecedesDfgCleanupOfAssertionOnlyDependencies() throws Exception {
        Path file = source("AssertionDependencies",
                "static int sample() { int checked = 1; int message = 2; " + "assert checked > 0 : message; System.out.println(3); return 4; }");
        Path withoutDependencies = source("WithoutDependencies", "static int sample() { System.out.println(3); return 4; }");
        var language = new JavaCpgLanguage();
        var dfgOnly = language.withNormalizations(List.of(DFG_NORMALIZATION));
        var removalAndDfg = language.withNormalizations(List.of(removeAssertion, DFG_NORMALIZATION));
        var plain = tokens(language.withNormalizations(List.of()), file, true);
        var removed = tokens(removalAndDfg, file, true);

        assertEquals(plain, tokens(dfgOnly, file, true));
        assertFalse(removed.contains(ASSERT_STATEMENT));
        assertFalse(removed.contains(VARIABLE_DECL));
        assertEquals(tokens(language.withNormalizations(List.of()), withoutDependencies, true), removed);
        assertEquals(plain, tokens(removalAndDfg, file, false));
    }

    @Test
    void dfgNormalizationRemovesNestedUnusedDeclarations() throws Exception {
        Path nested = source("NestedUnused", "static void report() { { int unused = 1; } System.out.println(1); }");
        Path withoutUnused = source("WithoutUnused", "static void report() { System.out.println(1); }");
        var language = new JavaCpgLanguage().withNormalizations(List.of(DFG_NORMALIZATION));

        assertTrue(tokens(language, nested, false).contains(VARIABLE_DECL));
        assertEquals(tokens(language, withoutUnused, true), tokens(language, nested, true));
    }

    @ParameterizedTest
    @ValueSource(strings = {"int[] unused = new int[dimension(size)];", "int[][] unused = new int[1][dimension(size)];"})
    void dfgNormalizationPreservesCallsInArrayDimensions(String allocation) throws Exception {
        Path file = source("ArrayDimension",
                "static int dimension(int size) { return size; } static void report() { int size = 2; " + allocation + " }");
        var language = new JavaCpgLanguage().withNormalizations(List.of(DFG_NORMALIZATION));

        assertEquals(tokens(language, file, false), tokens(language, file, true));
    }

    @ParameterizedTest
    @ValueSource(strings = {"int[] unused = new int[] { next(first), next(second) };", "int[] unused = { next(first), next(second) };",
            "int[][] unused = { { next(first) }, { next(second) } };"})
    void dfgNormalizationPreservesCallsInArrayInitializers(String allocation) throws Exception {
        Path file = source("ArrayInitializer",
                "static int next(int value) { return value; } static void report() { int first = 1; int second = 2; " + allocation + " }");
        var language = new JavaCpgLanguage().withNormalizations(List.of(DFG_NORMALIZATION));

        assertEquals(tokens(language, file, false), tokens(language, file, true));
    }

    @Test
    void dfgNormalizationKeepsWritesToStaticFieldsInOrder() throws Exception {
        // Neither field is read in this method, but other methods can observe both writes, and `fill` needs `cache` allocated
        // first.
        Path file = source("StaticFields", """
                static int[] cache;
                static int[] unused;
                static void fill(int n) { for (int i = 0; i < n; i++) { cache[i] = i; } }
                static void sample(int n) {
                    cache = new int[n];
                    unused = new int[n];
                    fill(n);
                }
                """);
        var language = new JavaCpgLanguage().withNormalizations(List.of(DFG_NORMALIZATION));

        var sampleTokens = language.parse(Set.of(file), true).stream().filter(token -> token.getLine() >= 5 && token.getLine() <= 7)
                .map(token -> token.getType()).toList();
        assertEquals(List.of(ASSIGNMENT, NEW_ARRAY, ASSIGNMENT, NEW_ARRAY, METHOD_CALL), sampleTokens);
    }

    @Test
    void dfgNormalizationStillRemovesUnusedLiteralArrayInitializers() throws Exception {
        Path file = source("LiteralArray", "static void report() { int[] unused = { 1, 2 }; }");
        var language = new JavaCpgLanguage().withNormalizations(List.of(DFG_NORMALIZATION));

        assertTrue(tokens(language, file, false).contains(VARIABLE_DECL));
        assertFalse(tokens(language, file, true).contains(VARIABLE_DECL));
    }

    @Test
    void dfgNormalizationKeepsWritesReadOnlyByLoopCondition() throws Exception {
        Path file = source("LoopCondition", "static int pow(int b) { int pow = 1; while (b != 0) { pow = pow * 2; b /= 2; } return pow; }");
        var language = new JavaCpgLanguage().withNormalizations(List.of(DFG_NORMALIZATION));

        assertEquals(Collections.frequency(tokens(language, file, false), ASSIGNMENT),
                Collections.frequency(tokens(language, file, true), ASSIGNMENT));
    }

    @Test
    void dfgNormalizationKeepsDeclarationsAssignedInForHeader() throws Exception {
        Path file = source("ForHeader", "static int last(int first, int elems) { int last = 0; int j; int i; "
                + "for (i = first, j = elems - 1; i != 0 && j >= 0; i = i - 1, j--) { last = j; } return last; }");
        var language = new JavaCpgLanguage().withNormalizations(List.of(DFG_NORMALIZATION));

        assertEquals(Collections.frequency(tokens(language, file, false), VARIABLE_DECL),
                Collections.frequency(tokens(language, file, true), VARIABLE_DECL));
    }

    @Test
    void dfgNormalizationKeepsWritesReadOnlyByIfCondition() throws Exception {
        Path file = source("IfCondition", "static int f(int x) { int r = 0; boolean flag = false; flag = x > 0; if (flag) { r = 1; } return r; }");
        var language = new JavaCpgLanguage().withNormalizations(List.of(DFG_NORMALIZATION));

        assertEquals(Collections.frequency(tokens(language, file, false), ASSIGNMENT),
                Collections.frequency(tokens(language, file, true), ASSIGNMENT));
    }

    @ParameterizedTest
    @ValueSource(strings = {"static int f(int[] x) { int r = 0; int[] k = null; k = x; for (int i : k) { r = r + 2; } return r; }",
            "static int f(AutoCloseable x) throws Exception { int r = 0; AutoCloseable k = null; k = x; try (AutoCloseable c = k) { r = 1; } return r; }"})
    void dfgNormalizationKeepsWritesReadOnlyByForEachOrTryHeader(String method) throws Exception {
        Path file = source("Header", method);
        var language = new JavaCpgLanguage().withNormalizations(List.of(DFG_NORMALIZATION));

        assertEquals(Collections.frequency(tokens(language, file, false), ASSIGNMENT),
                Collections.frequency(tokens(language, file, true), ASSIGNMENT));
    }

    @ParameterizedTest
    @ValueSource(strings = {"int unused = next(seed).state;", "int unused = next(seed).child.state;", "next(seed).state = 2;",
            "next(seed).state += 2;"})
    void dfgNormalizationPreservesCallsInFieldReceivers(String statement) throws Exception {
        Path file = source("FieldReceiver", "int state; FieldReceiver child; static FieldReceiver next(int seed) { return null; } "
                + "static void sample() { int seed = 1; " + statement + " }");
        var language = new JavaCpgLanguage().withNormalizations(List.of(DFG_NORMALIZATION));

        assertEquals(tokens(language, file, false), tokens(language, file, true));
    }

    @ParameterizedTest
    @ValueSource(strings = {"value = 3;", "value += 3;", "value = 3; System.out.println(value);"})
    void singleUseInliningPreservesVariablesWithWrites(String usage) throws Exception {
        Path file = source("WrittenVariable", "static void sample() { int value = 1; " + usage + " }");
        var language = new JavaCpgLanguage().withNormalizations(List.of(inlineSingleUseVariable));

        assertEquals(tokens(language, file, false), tokens(language, file, true));
    }

    @Test
    void singleUseInliningStillReplacesReadOnlyUsage() throws Exception {
        Path file = source("ReadVariable", "static int sample() { int value = 1; return value; }");
        var language = new JavaCpgLanguage().withNormalizations(List.of(inlineSingleUseVariable));

        assertTrue(tokens(language, file, false).contains(VARIABLE_DECL));
        assertFalse(tokens(language, file, true).contains(VARIABLE_DECL));
    }

    @Test
    void chainedSingleUseInliningKeepsTheInlinedCall() throws Exception {
        Path file = source("InliningChain", """
                static int compute(int size) { return size; }
                static int sample(int size) { int created = compute(size); int copy = created; return copy; }
                """);
        var language = new JavaCpgLanguage().withNormalizations(List.of(inlineSingleUseVariable));

        var plain = tokens(language, file, false);
        var normalized = tokens(language, file, true);
        assertFalse(normalized.contains(VARIABLE_DECL));
        assertEquals(plain.stream().filter(type -> type == METHOD_CALL).count(), normalized.stream().filter(type -> type == METHOD_CALL).count());
    }

    @Test
    void singleUseInliningKeepsAnInitializerWithAnUnresolvedDependency() throws Exception {
        Path file = source("UnresolvedDependency", """
                static int sample(int number) {
                    String text = Integer.toString(number);
                    String result = "";
                    for (int i = text.length(); i > 0; i--) result += i;
                    return Integer.parseInt(result);
                }
                """);
        var language = new JavaCpgLanguage().withNormalizations(List.of(inlineSingleUseVariable));

        assertEquals(tokens(language, file, false), tokens(language, file, true));
    }

    @Test
    void emptyRecordRemovalPreservesPopulatedEnums() throws Exception {
        Path file = directory.resolve("Directions.java");
        Files.writeString(file, "package game; enum Directions { UP, DOWN, LEFT, RIGHT }");
        var language = new JavaCpgLanguage().withNormalizations(List.of(removeEmptyRecord));

        var plain = tokens(language, file, false);
        assertTrue(plain.contains(ENUM_ELEMENT));
        assertEquals(plain, tokens(language, file, true));
    }

    @ParameterizedTest
    @ValueSource(strings = {"class Empty {}", "enum Empty {}"})
    void emptyRecordRemovalStillRemovesEmptyDeclarations(String declaration) throws Exception {
        Path file = directory.resolve("Empty.java");
        Files.writeString(file, "package example; " + declaration);
        var language = new JavaCpgLanguage().withNormalizations(List.of(removeEmptyRecord));

        assertEquals(List.of(FILE_END), tokens(language, file, true));
    }

    @Test
    void emptyRecordRemovalKeepsClassWithOnlyConstructor() throws Exception {
        Path file = directory.resolve("Constructed.java");
        Files.writeString(file, "package example; class Constructed { Constructed(int value) { System.out.println(value); } }");
        var language = new JavaCpgLanguage().withNormalizations(List.of(removeEmptyRecord));

        assertTrue(tokens(language, file, true).contains(RECORD_DECL_BEGIN));
    }

    @Test
    void emptyRecordRemovalKeepsClassWithOnlyNestedClass() throws Exception {
        Path file = directory.resolve("Outer.java");
        Files.writeString(file, "package example; class Outer { static class Inner { } }");
        var language = new JavaCpgLanguage().withNormalizations(List.of(removeEmptyRecord));

        assertTrue(tokens(language, file, true).contains(RECORD_DECL_BEGIN));
    }

    @Test
    void emptyRecordRemovalKeepsClassWithOnlyInitializer() throws Exception {
        Path file = directory.resolve("Initialized.java");
        Files.writeString(file, "package example; class Initialized { static { System.out.println(1); } }");
        var language = new JavaCpgLanguage().withNormalizations(List.of(removeEmptyRecord));

        assertTrue(tokens(language, file, true).contains(RECORD_DECL_BEGIN));
    }

    @Test
    void emptyRecordRemovalDoesNotDependOnFileOrder() throws Exception {
        var language = new JavaCpgLanguage().withNormalizations(List.of(removeEmptyRecord));
        String caller = "package example; class ASync { void run() { try { work(); } catch (LoadError e) { "
                + "System.out.println(e.getMessage()); } } void work() throws LoadError { } }";
        Path callerFirst = Files.writeString(directory.resolve("ASync.java"), caller);
        Path callerLast = Files.writeString(directory.resolve("ZSync.java"), caller);
        Path loadError = Files.writeString(directory.resolve("LoadError.java"), "package example; class LoadError extends Exception {}");

        var firstOrder = tokens(language, Set.of(callerFirst, loadError), true);
        var lastOrder = tokens(language, Set.of(callerLast, loadError), true);
        assertEquals(1, Collections.frequency(firstOrder, RECORD_DECL_BEGIN));
        assertEquals(1, Collections.frequency(lastOrder, RECORD_DECL_BEGIN));
    }

    @Test
    void obligatoryAndUnknownNormalizationsCannotBeSelected() {
        var language = new JavaCpgLanguage();
        assertFalse(language.availableNormalizations().contains(wrapThenStatement));
        assertThrows(IllegalArgumentException.class, () -> language.withNormalizations(List.of(wrapThenStatement)));
        assertThrows(IllegalArgumentException.class, () -> language.withNormalizations(List.of(() -> "unknown")));
    }

    @Test
    void registrationIsOrderedIdempotentAndLocal() {
        var adapter = new CpgAdapter(wrapThenStatement, forStatementToWhileStatement, ifWithNegatedConditionResolution, inlineSingleUseVariable,
                forStatementToWhileStatement);
        assertEquals(List.of(forStatementToWhileStatement, ifWithNegatedConditionResolution),
                adapter.snapshot(true).forPhase(ExecutionPhase.AST_TRANSFORM, new GraphMutationContext()).getTransformations());
        adapter.clearTransformations();
        adapter.addTransformation(wrapThenStatement);
        assertEquals(List.of(wrapThenStatement), adapter.snapshot(true).transformations());
        assertTrue(new CpgAdapter().snapshot(true).transformations().isEmpty());
    }

    @Test
    void snapshotsAndPassConfigurationsAreImmutable() {
        var adapter = new CpgAdapter(wrapThenStatement, forStatementToWhileStatement);
        var snapshot = adapter.snapshot(true);
        adapter.clearTransformations();
        adapter.addTransformation(inlineSingleUseVariable);
        assertEquals(List.of(wrapThenStatement, forStatementToWhileStatement), snapshot.transformations());
        assertThrows(UnsupportedOperationException.class, () -> snapshot.transformations().clear());
        var input = new ArrayList<>(List.of(forStatementToWhileStatement));
        var configuration = new TransformationPassConfiguration(input, new GraphMutationContext());
        input.clear();
        assertEquals(List.of(forStatementToWhileStatement), configuration.getTransformations());
        assertThrows(UnsupportedOperationException.class, () -> configuration.getTransformations().clear());
    }

    @Test
    void configurationMutationsAndSnapshotsCanRunConcurrently() throws Exception {
        var adapter = new CpgAdapter(wrapThenStatement);
        var original = adapter.snapshot(true);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var writer = executor.submit(() -> {
                for (int i = 0; i < 1000; i++) {
                    adapter.addTransformation(forStatementToWhileStatement);
                    adapter.clearTransformations();
                }
            });
            var reader = executor.submit(() -> {
                for (int i = 0; i < 1000; i++) {
                    var selection = adapter.snapshot(true).transformations();
                    assertTrue(selection.equals(List.of(wrapThenStatement))
                            || selection.equals(List.of(wrapThenStatement, forStatementToWhileStatement)));
                }
            });
            writer.get();
            reader.get();
        }
        assertEquals(List.of(wrapThenStatement), original.transformations());
    }

    @Test
    void unnormalizedSnapshotDoesNotOverwriteReorderingPreference() {
        var adapter = new CpgAdapter(wrapThenStatement, forStatementToWhileStatement);
        assertFalse(adapter.snapshot(false).reorderingEnabled());
        assertEquals(List.of(wrapThenStatement), adapter.snapshot(false).transformations());
        assertTrue(adapter.snapshot(true).reorderingEnabled());
        adapter.setReorderingEnabled(false);
        adapter.snapshot(false);
        assertFalse(adapter.snapshot(true).reorderingEnabled());
    }

    @Test
    void standardPresetMustBeSelectedExplicitlyAfterReset() throws Exception {
        Path file = source("Inline", "static int twice(int value) { int doubled=value*2; return doubled; }");
        var language = new JavaCpgLanguage();
        language.resetTransformations();
        var obligatoryOnly = tokens(language, file, true);
        language.addTransformations(language.standardTransformations());
        var standard = tokens(language, file, true);
        assertFalse(obligatoryOnly.equals(standard), "Standard preset must enable local inlining");
        language.resetTransformations();
        assertEquals(obligatoryOnly, tokens(language, file, true));
    }
}
