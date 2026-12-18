package de.jplag.cli;

import static de.jplag.java_cpg.transformation.TransformationRepository.forStatementToWhileStatement;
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
import de.jplag.java_cpg.JavaCpgLanguage;
import de.jplag.options.JPlagOptions;

class CheckpointReplayIntegrationTest {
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
        assertSameComparison(expected, comparison.compareAt(comparison.scopeCount()));

        var offOptions = new JPlagOptions(language, Set.of(root), Set.of()).with().normalize(false).minimumTokenMatch(9).build();
        var off = JPlag.runConfiguration(offOptions).getAllComparisons().getFirst();
        assertSameComparison(off, comparison.compareAt(0));

        var trace = comparison.analyze();
        assertEquals(2, trace.size());
        var before = trace.getFirst();
        var after = trace.getLast();
        assertEquals(forStatementToWhileStatement.name(), after.completedScope());
        assertEquals(Correspondence.fromComparison(expected), after.selection());
        assertEquals(after.selection(), after.localRuns().keySet());
        assertTrue(after.selection().stream().anyMatch(pair -> !before.selection().contains(pair)));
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
