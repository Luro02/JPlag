package de.jplag.cli;

import static de.jplag.java_cpg.token.CpgTokenType.METHOD_DECL_BEGIN;
import static de.jplag.java_cpg.transformation.TransformationRepository.forStatementToWhileStatement;
import static de.jplag.java_cpg.transformation.TransformationRepository.removeAssertion;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.jplag.JPlag;
import de.jplag.JPlagComparison;
import de.jplag.Token;
import de.jplag.analysis.CheckpointComparison;
import de.jplag.analysis.Correspondence;
import de.jplag.analysis.NormalizationAnalysisOptions;
import de.jplag.analysis.delta.DeltaRecorder;
import de.jplag.java_cpg.JavaCpgLanguage;
import de.jplag.options.JPlagOptions;

class CheckpointReplayIntegrationTest {
    @Test
    void resolvingArrayArgumentsDoesNotMoveMethodsBetweenCheckpoints(@TempDir Path root) throws Exception {
        Path file = Files.writeString(root.resolve("Matrix.java"), """
                class Matrix {
                    public static void main(String[] args) {
                        int[][] matrix = new int[1][1];
                        trace(matrix);
                    }
                    static void unused() {}
                    static void trace(int[][] matrix) {}
                }
                """);
        assertStableMethodOrder(file, List.of(2, 7, 6));
    }

    @Test
    void resolvingLibraryCallDoesNotMoveLocalMethodWithSameName(@TempDir Path root) throws Exception {
        Path file = Files.writeString(root.resolve("Main.java"), """
                import java.util.ArrayList;
                import java.util.List;
                class Main {
                    public static void main(String[] args) {
                        List<String> list = new ArrayList<>();
                        list.add("x");
                    }
                    static void unused() {}
                    static void add(String value) {}
                }
                """);
        assertStableMethodOrder(file, List.of(4, 9, 8));
    }

    private static void assertStableMethodOrder(Path file, List<Integer> expectedLines) throws Exception {
        var language = new JavaCpgLanguage().withNormalizations(List.of());
        var recorder = new DeltaRecorder();
        var tokens = language.parse(Set.of(file), true, recorder);
        var history = recorder.complete();

        assertEquals(expectedLines, methodLines(history.baseline()));
        assertTrue(history.steps().isEmpty());
    }

    @Test
    void removingAnAssertionMovesTheMethodCalledOnlyFromThatAssertion(@TempDir Path root) throws Exception {
        Path file = Files.writeString(root.resolve("Main.java"), """
                class Main {
                    public static void main(String[] args) {
                        assert check();
                        work();
                    }
                    static void work() {}
                    static boolean check() { return true; }
                }
                """);
        var language = new JavaCpgLanguage().withNormalizations(List.of(removeAssertion));
        var recorder = new DeltaRecorder();
        var tokens = language.parse(Set.of(file), true, recorder);
        var checkpoints = recorder.complete().checkpoints();

        assertEquals(List.of(2, 7, 6), methodLines(checkpoints.getFirst().tokens()));
        assertEquals(removeAssertion, checkpoints.getLast().normalization());
        assertEquals(List.of(2, 6, 7), methodLines(checkpoints.getLast().tokens()));
    }

    private static List<Integer> methodLines(List<Token> tokens) {
        return tokens.stream().filter(token -> token.getType() == METHOD_DECL_BEGIN).map(Token::getStartLine).toList();
    }

    @Test
    void replayReproducesComparisonsBeforeAndAfterLoopNormalization(@TempDir Path root) throws Exception {
        String program = """
                class Loop {
                    static int sum(int[] values) {
                        int sum = 0;
                        for (int i = 0; i < values.length; i++) {
                            sum += values[i];
                        }
                        return sum;
                    }
                }
                """;
        String refactored = program.replace("for (int i = 0; i < values.length; i++) {", "int i = 0;\n        while (i < values.length) {")
                .replace("sum += values[i];", "sum += values[i];\n            i++;");
        writeSubmission(root, "left", program);
        writeSubmission(root, "right", refactored);

        var language = new JavaCpgLanguage().withNormalizations(List.of(forStatementToWhileStatement));
        var options = new JPlagOptions(language, Set.of(root), Set.of()).with().normalize(true).minimumTokenMatch(9)
                .normalizationAnalysisOptions(new NormalizationAnalysisOptions(true)).build();
        var production = JPlag.runConfiguration(options);
        var expected = production.getAllComparisons().getFirst();

        var comparison = new CheckpointComparison(expected, options);
        assertSameComparison(expected, comparison.compareAt(comparison.normalizationCount()));

        var offOptions = new JPlagOptions(language, Set.of(root), Set.of()).with().normalize(false).minimumTokenMatch(9).build();
        var off = JPlag.runConfiguration(offOptions).getAllComparisons().getFirst();
        assertSameComparison(off, comparison.compareAt(0));

        assertEquals(1, comparison.normalizationCount());
        var before = comparison.checkpoint(0);
        var after = comparison.checkpoint(1);
        assertEquals(forStatementToWhileStatement, after.normalization());
        assertEquals(Correspondence.fromComparison(expected), after.selection().get());
        assertEquals(after.selection().get(), after.localRuns().get().keySet());
        assertTrue(after.selection().get().stream().anyMatch(pair -> !before.selection().get().contains(pair)));
    }

    private static void writeSubmission(Path root, String name, String program) throws IOException {
        Path submission = Files.createDirectory(root.resolve(name));
        Files.writeString(submission.resolve("Loop.java"), program);
    }

    private static void assertSameComparison(JPlagComparison expected, JPlagComparison actual) {
        assertEquals(expected, actual);
        verifyTokens(expected.firstSubmission().getTokenList(), actual.firstSubmission().getTokenList());
        verifyTokens(expected.secondSubmission().getTokenList(), actual.secondSubmission().getTokenList());
    }

    private static void verifyTokens(List<Token> expected, List<Token> actual) {
        assertEquals(expected.stream().map(Token::identity).toList(), actual.stream().map(Token::identity).toList());
        assertEquals(expected.stream().map(Token::getType).toList(), actual.stream().map(Token::getType).toList());
    }
}
