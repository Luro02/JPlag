package de.jplag.analysis;

import static de.jplag.SharedTokenType.FILE_END;
import static de.jplag.analysis.SubmissionCorrespondenceTest.submission;
import static de.jplag.analysis.SubmissionCorrespondenceTest.token;
import static de.jplag.java.JavaTokenType.J_ASSIGN;
import static de.jplag.java.JavaTokenType.J_RETURN;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.spy;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.jplag.JPlagComparison;
import de.jplag.Normalization;
import de.jplag.Submission;
import de.jplag.Token;
import de.jplag.analysis.delta.Delta;
import de.jplag.analysis.delta.DeltaRecorder;
import de.jplag.analysis.history.NormalizationHistory;
import de.jplag.comparison.GreedyStringTiling;
import de.jplag.comparison.TokenSequenceMapper;
import de.jplag.java.JavaLanguage;
import de.jplag.options.JPlagOptions;

class CheckpointComparisonTest {
    private static final Normalization NORMALIZE = () -> "normalize";
    private final JPlagOptions options = new JPlagOptions(new JavaLanguage(), Set.of(), Set.of()).withMinimumTokenMatch(3);
    private final Token a = token("a", J_ASSIGN);
    private final Token b = token("b", J_ASSIGN);
    private final Token c = token("c", J_ASSIGN);
    private final Token end = token("end", FILE_END);
    private final List<Token> left = List.of(a, b, c, end);
    private final List<Token> right = List.of(token("x", J_ASSIGN), token("y", J_ASSIGN), token("z", J_ASSIGN), token("end", FILE_END));
    private final Submission leftSubmission = spy(submission("left", left));
    private final Submission rightSubmission = spy(submission("right", right));
    private final JPlagComparison noMatches = new JPlagComparison(leftSubmission, rightSubmission, List.of(), List.of());

    @Test
    void keepsProductionOrderWhenGstSwapsSubmissionsAtTheBaseline() {
        var longer = List.of(token("extra", J_RETURN), a, b, c, end);
        var comparison = comparison(history(longer, left), history(right, right));

        assertEquals("right", comparison.compareAt(0).firstSubmission().getName());
        assertEquals("left", comparison.compareAt(comparison.normalizationCount()).firstSubmission().getName());

        var trace = comparison.analyze();
        assertTrue(trace.getFirst().selection().contains(new Correspondence("a", "x")));
        assertEquals(trace.getLast().selection(), trace.getFirst().selection());
        assertEquals(trace.getLast().localRuns(), trace.getFirst().localRuns());
    }

    @Test
    void typeChangeMakesAnExistingRunLongEnoughForGst() {
        var before = List.of(a, b, token("c", J_RETURN), end);
        var trace = comparison(history(before, left), history(right, right)).analyze();
        var first = new Correspondence("a", "x");
        var last = new Correspondence("c", "z");

        assertTrue(trace.getFirst().selection().isEmpty());
        assertEquals(new LocalRun(first, new Correspondence("b", "y"), 2), trace.getFirst().localRuns().get(first));
        assertFalse(trace.getFirst().localRuns().containsKey(last));
        assertTrue(trace.getLast().selection().contains(last));
        assertEquals(new LocalRun(first, last, 3), trace.getLast().localRuns().get(first));
    }

    @Test
    void removingACompetingTileChangesPartnersWithoutGrowingTheLocalRun() {
        var before = new ArrayList<>(List.of(token("i", J_ASSIGN), token("j", J_ASSIGN), token("k", J_ASSIGN), token("separator", J_RETURN)));
        before.addAll(right);
        var trace = comparison(history(left, left), history(before, right)).analyze();
        var pair = new Correspondence("a", "x");

        assertTrue(trace.getFirst().selection().contains(new Correspondence("a", "i")));
        assertTrue(trace.getLast().selection().contains(pair));
        assertEquals(3, trace.getFirst().localRuns().get(pair).length());
        assertEquals(trace.getFirst().localRuns(), trace.getLast().localRuns());
    }

    @Test
    void shiftingOnlyOneStreamChangesRunEndpointsAtConstantLength() {
        var trace = comparison(history(List.of(a, b, end), List.of(b, c, end), left), history(right, right, right)).analyze();
        var middle = new Correspondence("b", "y");
        var start = new Correspondence("a", "x");

        assertEquals(new LocalRun(start, middle, 2), trace.getFirst().localRuns().get(middle));
        assertEquals(new LocalRun(middle, new Correspondence("c", "z"), 2), trace.get(1).localRuns().get(middle));
        assertFalse(trace.get(1).localRuns().containsKey(start));
        assertTrue(trace.getLast().selection().contains(start));
    }

    @Test
    void unchangedStepsKeepTheirNormalizationsAndTheFinalProductionSelection() {
        Normalization inline = () -> "inline";
        Normalization move = () -> "move";
        var first = unchanged(inline);
        var last = unchanged(move);
        setHistories(new NormalizationHistory(left, List.of(first, last)), new NormalizationHistory(right, List.of(first, last)));
        var comparison = new CheckpointComparison(noMatches, options);

        var trace = comparison.analyze();
        assertEquals(3, trace.size());
        assertFalse(trace.getFirst().selection().isEmpty());
        assertEquals(inline, trace.get(1).normalization());
        assertEquals(trace.getFirst().selection(), trace.get(1).selection());
        assertEquals(move, trace.getLast().normalization());
        assertTrue(trace.getLast().selection().isEmpty());
        assertFalse(comparison.compareAt(comparison.normalizationCount()).matches().isEmpty());
    }

    @Test
    void noNormalizationsProducesOneBaselineObservation() {
        var trace = comparison(history(left), history(right)).analyze();

        assertEquals(1, trace.size());
        var baseline = trace.getFirst();
        assertNull(baseline.normalization());
        assertEquals(3, baseline.selection().size());
        assertEquals(baseline.selection(), baseline.localRuns().keySet());
    }

    @Test
    void noFinalMatchesStillRetainsEarlierSelection() {
        var empty = List.of(right.getLast());
        rightSubmission.setTokenList(empty);
        var trace = comparison(history(left, left), history(right, empty)).analyze();

        assertEquals(3, trace.getFirst().selection().size());
        assertTrue(trace.getLast().selection().isEmpty());
        assertTrue(trace.stream().allMatch(observation -> observation.localRuns().isEmpty()));
    }

    @Test
    void rejectsFinalReplayWithDifferentIdentityOrType() {
        for (Token changed : List.of(token("different", J_ASSIGN), token("a", J_RETURN))) {
            setHistories(history(List.of(changed, b, c, end)), history(right));
            assertThrows(IllegalArgumentException.class, () -> new CheckpointComparison(noMatches, options));
        }
    }

    @Test
    void rejectsIntermediateStreamWithoutTerminatingExcludedToken() {
        setHistories(history(List.of(a, b, c), left), history(right, right));
        assertThrows(IllegalArgumentException.class, () -> new CheckpointComparison(noMatches, options));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "inline"})
    void rejectsMissingOrDifferentNormalizations(String rightName) {
        var leftHistory = new NormalizationHistory(left, List.of(unchanged(NORMALIZE)));
        Normalization other = () -> rightName;
        var rightHistory = new NormalizationHistory(right, rightName.isEmpty() ? List.of() : List.of(unchanged(other)));

        setHistories(leftHistory, rightHistory);
        assertThrows(IllegalArgumentException.class, () -> new CheckpointComparison(noMatches, options));
    }

    private CheckpointComparison comparison(NormalizationHistory leftHistory, NormalizationHistory rightHistory) {
        setHistories(leftHistory, rightHistory);
        var mapper = new TokenSequenceMapper(leftSubmission, rightSubmission);
        var matches = new GreedyStringTiling(options, mapper).compare(leftSubmission, rightSubmission);
        return new CheckpointComparison(matches, options);
    }

    private void setHistories(NormalizationHistory leftHistory, NormalizationHistory rightHistory) {
        doReturn(Optional.of(leftHistory)).when(leftSubmission).getNormalizationHistory();
        doReturn(Optional.of(rightHistory)).when(rightSubmission).getNormalizationHistory();
    }

    @SafeVarargs
    private static NormalizationHistory history(List<Token> baseline, List<Token>... checkpoints) {
        var recorder = new DeltaRecorder();
        recorder.initialize(() -> baseline);
        for (var checkpoint : checkpoints) {
            recorder.record(NORMALIZE, () -> checkpoint);
        }
        return recorder.complete();
    }

    private static NormalizationHistory.Step unchanged(Normalization normalization) {
        return new NormalizationHistory.Step(normalization, new Delta<>(List.of()));
    }
}
