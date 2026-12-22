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
import java.util.stream.IntStream;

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

        var trace = checkpoints(comparison);
        assertTrue(trace.getFirst().selection().get().contains(new Correspondence("a", "x")));
        assertEquals(trace.getLast().selection().get(), trace.getFirst().selection().get());
        assertEquals(trace.getLast().localRuns().get(), trace.getFirst().localRuns().get());
    }

    @Test
    void typeChangeMakesAnExistingRunLongEnoughForGst() {
        var before = List.of(a, b, token("c", J_RETURN), end);
        var trace = checkpoints(comparison(history(before, left), history(right, right)));
        var first = new Correspondence("a", "x");
        var last = new Correspondence("c", "z");

        assertTrue(trace.getFirst().selection().get().isEmpty());
        assertEquals(new LocalRun(first, new Correspondence("b", "y"), 2), trace.getFirst().localRuns().get().get(first));
        assertFalse(trace.getFirst().localRuns().get().containsKey(last));
        assertTrue(trace.getLast().selection().get().contains(last));
        assertEquals(new LocalRun(first, last, 3), trace.getLast().localRuns().get().get(first));
    }

    @Test
    void removingACompetingTileChangesPartnersWithoutGrowingTheLocalRun() {
        var before = new ArrayList<>(List.of(token("i", J_ASSIGN), token("j", J_ASSIGN), token("k", J_ASSIGN), token("separator", J_RETURN)));
        before.addAll(right);
        var trace = checkpoints(comparison(history(left, left), history(before, right)));
        var pair = new Correspondence("a", "x");

        assertTrue(trace.getFirst().selection().get().contains(new Correspondence("a", "i")));
        assertTrue(trace.getLast().selection().get().contains(pair));
        assertEquals(3, trace.getFirst().localRuns().get().get(pair).length());
        assertEquals(trace.getFirst().localRuns().get(), trace.getLast().localRuns().get());
    }

    @Test
    void shiftingOnlyOneStreamChangesRunEndpointsAtConstantLength() {
        var trace = checkpoints(comparison(history(List.of(a, b, end), List.of(b, c, end), left), history(right, right, right)));
        var middle = new Correspondence("b", "y");
        var start = new Correspondence("a", "x");

        assertEquals(new LocalRun(start, middle, 2), trace.getFirst().localRuns().get().get(middle));
        assertEquals(new LocalRun(middle, new Correspondence("c", "z"), 2), trace.get(1).localRuns().get().get(middle));
        assertFalse(trace.get(1).localRuns().get().containsKey(start));
        assertTrue(trace.getLast().selection().get().contains(start));
    }

    @Test
    void unchangedStepsKeepTheirNormalizationsAndTheFinalProductionSelection() {
        Normalization inline = () -> "inline";
        Normalization move = () -> "move";
        var first = unchanged(inline);
        var last = unchanged(move);
        setHistories(new NormalizationHistory(left, List.of(first, last)), new NormalizationHistory(right, List.of(first, last)));
        var comparison = new CheckpointComparison(noMatches, options);

        var trace = checkpoints(comparison);
        assertEquals(3, trace.size());
        assertFalse(trace.getFirst().selection().get().isEmpty());
        assertEquals(inline, trace.get(1).normalization());
        assertEquals(trace.getFirst().selection().get(), trace.get(1).selection().get());
        assertEquals(move, trace.getLast().normalization());
        assertTrue(trace.getLast().selection().get().isEmpty());
        assertFalse(comparison.compareAt(comparison.normalizationCount()).matches().isEmpty());
    }

    @Test
    void noNormalizationsProducesOneBaselineObservation() {
        var trace = checkpoints(comparison(history(left), history(right)));

        assertEquals(1, trace.size());
        var baseline = trace.getFirst();
        assertNull(baseline.normalization());
        assertEquals(3, baseline.selection().get().size());
        assertEquals(baseline.selection().get(), baseline.localRuns().get().keySet());
    }

    @Test
    void noFinalMatchesStillRetainsEarlierSelection() {
        var empty = List.of(right.getLast());
        rightSubmission.setTokenList(empty);
        var trace = checkpoints(comparison(history(left, left), history(right, empty)));

        assertEquals(3, trace.getFirst().selection().get().size());
        assertTrue(trace.getLast().selection().get().isEmpty());
        assertTrue(trace.stream().allMatch(observation -> observation.localRuns().get().isEmpty()));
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

    private static List<ComparisonCheckpoint> checkpoints(CheckpointComparison comparison) {
        return IntStream.rangeClosed(0, comparison.normalizationCount()).mapToObj(comparison::checkpoint).toList();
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
