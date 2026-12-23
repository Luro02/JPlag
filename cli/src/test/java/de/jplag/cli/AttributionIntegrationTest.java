package de.jplag.cli;

import static de.jplag.java_cpg.transformation.TransformationRepository.forStatementToWhileStatement;
import static de.jplag.java_cpg.transformation.TransformationRepository.removeAssertion;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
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
import de.jplag.Normalization;
import de.jplag.TokenType;
import de.jplag.analysis.Correspondence;
import de.jplag.analysis.NormalizationAnalysisOptions;
import de.jplag.analysis.attribution.ConfigurationComparisons;
import de.jplag.analysis.attribution.methods.CappedRunGrowth;
import de.jplag.analysis.attribution.methods.LeaveOneOut;
import de.jplag.analysis.attribution.methods.SelectionGain;
import de.jplag.cli.test.CliArgument;
import de.jplag.cli.test.CliTest;
import de.jplag.exceptions.ExitException;
import de.jplag.java_cpg.JavaCpgLanguage;
import de.jplag.java_cpg.token.CpgTokenType;
import de.jplag.options.JPlagOptions;

class AttributionIntegrationTest extends CliTest {
    @Test
    void attributesMatchesThatDependOnLoopConversionAndAssertionRemoval(@TempDir Path root) throws Exception {
        writeSubmissions(root);

        List<Normalization> enabled = List.of(forStatementToWhileStatement, removeAssertion);
        var language = new JavaCpgLanguage().withNormalizations(enabled);
        var options = new JPlagOptions(language, Set.of(root), Set.of()).with().normalize(true).minimumTokenMatch(9)
                .normalizationAnalysisOptions(new NormalizationAnalysisOptions(true)).build();
        var comparison = JPlag.runConfiguration(options).getAllComparisons().getFirst();
        var trace = new ConfigurationComparisons(language, options, enabled, List.of(comparison)).trace(comparison);

        var selectionGain = new SelectionGain().attribute(trace);
        var cappedGrowth = new CappedRunGrowth().attribute(trace);
        var leaveOneOut = new LeaveOneOut().attribute(trace);
        Set<Normalization> both = Set.of(forStatementToWhileStatement, removeAssertion);

        // The loop only lines up after its conversion, and is long enough only once the assertion before it is gone.
        var loop = pairAt(comparison, CpgTokenType.WHILE_STATEMENT, 5);
        assertEquals(Set.of(removeAssertion), selectionGain.normalizationsFor(loop));
        assertEquals(both, cappedGrowth.normalizationsFor(loop));
        assertEquals(both, leaveOneOut.normalizationsFor(loop));

        // Converting the loop does not lengthen the run before the assertion, but the match still depends on it.
        var beforeLoop = pairAt(comparison, CpgTokenType.METHOD_DECL_BEGIN, 2);
        assertEquals(Set.of(removeAssertion), selectionGain.normalizationsFor(beforeLoop));
        assertEquals(Set.of(removeAssertion), cappedGrowth.normalizationsFor(beforeLoop));
        assertEquals(both, leaveOneOut.normalizationsFor(beforeLoop));

        var untouchedMethod = pairAt(comparison, CpgTokenType.METHOD_DECL_BEGIN, 12);
        assertEquals(Set.of(), selectionGain.normalizationsFor(untouchedMethod));
        assertEquals(Set.of(), cappedGrowth.normalizationsFor(untouchedMethod));
        assertEquals(Set.of(), leaveOneOut.normalizationsFor(untouchedMethod));
    }

    @Test
    void normalizationAnalysisAttributesWithTheChosenMethod(@TempDir Path root) throws Exception {
        writeSubmissions(root);
        var options = new JPlagOptions(new JavaCpgLanguage(), Set.of(root), Set.of()).withMinimumTokenMatch(9);

        // The match before the loop also depends on the loop conversion, which only leave-one-out names.
        assertEquals(Set.of(removeAssertion), attributionBeforeLoop(options, new NormalizationAnalysisOptions(true)));
        assertEquals(Set.of(forStatementToWhileStatement, removeAssertion),
                attributionBeforeLoop(options, new NormalizationAnalysisOptions(true, "leave-one-out")));
    }

    @Test
    void commandLinePassesTheAttributionMethodOn() throws Exception {
        var options = runCliForOptions(args -> args.with(CliArgument.ATTRIBUTION_METHOD, "leave-one-out"));

        assertEquals("leave-one-out", options.normalizationAnalysisOptions().attributionMethod());
    }

    @Test
    void commandLineRejectsUnknownAttributionMethodsAndListsTheAvailableOnes() {
        var exception = assertThrows(CliException.class, () -> runCli(args -> args.with(CliArgument.ATTRIBUTION_METHOD, "guess")));

        assertTrue(exception.getCause().getMessage().contains("selection-gain"));
    }

    private static Set<Normalization> attributionBeforeLoop(JPlagOptions options, NormalizationAnalysisOptions analysis) throws ExitException {
        var result = JPlag.run(options.withNormalizationAnalysisOptions(analysis));
        var comparison = result.getAllComparisons().getFirst();
        var attribution = result.getAttribution(comparison);
        return attribution.get(pairAt(comparison, CpgTokenType.METHOD_DECL_BEGIN, 2));
    }

    private static void writeSubmissions(Path root) throws IOException {
        String original = """
                class Main {
                    static int sum(int[] values) {
                        int sum = 0;
                        assert values != null;
                        for (int i = 0; i < values.length; i++) {
                            sum += values[i];
                        }
                        assert sum >= 0;
                        return sum;
                    }

                    static int twice(int value) {
                        int result = value;
                        result += value;
                        if (result > 0) {
                            result++;
                        }
                        return result;
                    }
                }
                """;
        String refactored = original.replace("        assert values != null;\n", "").replace("        assert sum >= 0;\n", "")
                .replace("for (int i = 0; i < values.length; i++) {", "int i = 0;\n        while (i < values.length) {")
                .replace("sum += values[i];", "sum += values[i];\n            i++;");
        Files.writeString(Files.createDirectory(root.resolve("left")).resolve("Main.java"), original);
        Files.writeString(Files.createDirectory(root.resolve("right")).resolve("Main.java"), refactored);
    }

    // Finds the matched pair by its token in the first submission, as the token is after all normalizations.
    private static Correspondence pairAt(JPlagComparison comparison, TokenType type, int line) {
        var token = comparison.firstSubmission().getTokenList().stream()
                .filter(candidate -> candidate.getType() == type && candidate.getStartLine() == line).findFirst().orElseThrow();
        return Correspondence.fromComparison(comparison).stream().filter(pair -> pair.leftId().equals(token.identity())).findFirst().orElseThrow();
    }
}
