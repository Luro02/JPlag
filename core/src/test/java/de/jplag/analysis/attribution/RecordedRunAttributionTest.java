package de.jplag.analysis.attribution;

import static de.jplag.SharedTokenType.FILE_END;
import static de.jplag.java.JavaTokenType.J_ASSIGN;
import static de.jplag.java.JavaTokenType.J_BREAK;
import static de.jplag.java.JavaTokenType.J_CONTINUE;
import static de.jplag.java.JavaTokenType.J_RETURN;
import static de.jplag.java.JavaTokenType.J_THROW;
import static de.jplag.java.JavaTokenType.J_YIELD;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Test;

import de.jplag.JPlagComparison;
import de.jplag.NormalizableLanguage;
import de.jplag.Normalization;
import de.jplag.Submission;
import de.jplag.Token;
import de.jplag.TokenType;
import de.jplag.analysis.Correspondence;
import de.jplag.analysis.attribution.methods.CappedRunGrowth;
import de.jplag.analysis.attribution.methods.DirectAttribution;
import de.jplag.analysis.attribution.methods.DirectAttributionWithMoves;
import de.jplag.analysis.attribution.methods.LastEntry;
import de.jplag.analysis.attribution.methods.ReplayAblation;
import de.jplag.analysis.attribution.methods.SelectionGain;
import de.jplag.analysis.delta.DeltaRecorder;
import de.jplag.analysis.history.NormalizationHistory;
import de.jplag.comparison.GreedyStringTiling;
import de.jplag.comparison.TokenSequenceMapper;
import de.jplag.java.JavaLanguage;
import de.jplag.options.JPlagOptions;

/**
 * Tests the attribution methods that only need the recorded run.
 */
class RecordedRunAttributionTest {
    private static final Normalization FIRST = () -> "first";
    private static final Normalization SECOND = () -> "second";
    private static final Normalization THIRD = () -> "third";

    private final JPlagOptions options = new JPlagOptions(new JavaLanguage(), Set.of(), Set.of()).withMinimumTokenMatch(3);

    private final Token a = token("a", J_ASSIGN);
    private final Token b = token("b", J_RETURN);
    private final Token c = token("c", J_BREAK);
    private final Token x = token("x", J_CONTINUE);
    private final Token y = token("y", J_THROW);
    private final Token end = token("end", FILE_END);

    private final List<Token> other = List.of(token("a'", J_ASSIGN), token("b'", J_RETURN), token("c'", J_BREAK), token("end'", FILE_END));
    private final Correspondence pairA = new Correspondence("a", "a'");
    private final Correspondence pairB = new Correspondence("b", "b'");
    private final Correspondence pairC = new Correspondence("c", "c'");

    @Test
    void selectionGainNamesOnlyTheStepThatCompletesTheMatch() {
        var trace = trace(List.of(a, x, b, y, c, end), change(FIRST, a, b, y, c, end), change(SECOND, a, b, c, end));
        var result = new SelectionGain().attribute(trace);

        assertEquals(Set.of(SECOND), result.normalizationsFor(pairA));
        assertEquals(Set.of(SECOND), result.normalizationsFor(pairB));
        assertEquals(Set.of(SECOND), result.normalizationsFor(pairC));
    }

    @Test
    void cappedRunGrowthNamesEveryStepThatLengthensTheShortRun() {
        var trace = trace(List.of(a, x, b, y, c, end), change(FIRST, a, b, y, c, end), change(SECOND, a, b, c, end));
        var result = new CappedRunGrowth().attribute(trace);

        assertEquals(Set.of(FIRST, SECOND), result.normalizationsFor(pairA));
        assertEquals(Set.of(FIRST, SECOND), result.normalizationsFor(pairB));
        assertEquals(Set.of(SECOND), result.normalizationsFor(pairC));
    }

    @Test
    void pairThatIsLostAndRegainedIsAttributedToBothGains() {
        var trace = trace(List.of(a, b, x, c, end), change(FIRST, a, b, c, end), change(SECOND, a, b, y, c, end), change(THIRD, a, b, c, end));

        assertEquals(Set.of(FIRST, THIRD), new SelectionGain().attribute(trace).normalizationsFor(pairA));
        assertEquals(Set.of(FIRST, THIRD), new CappedRunGrowth().attribute(trace).normalizationsFor(pairA));
    }

    @Test
    void lastEntryNamesOnlyTheLastGainOfAPairThatIsLostAndRegained() {
        var trace = trace(List.of(a, b, x, c, end), change(FIRST, a, b, c, end), change(SECOND, a, b, y, c, end), change(THIRD, a, b, c, end));

        assertEquals(Set.of(THIRD), new LastEntry().attribute(trace).normalizationsFor(pairA));
    }

    @Test
    void lastEntryNamesNothingForAPairThatIsMatchedSinceTheBaseline() {
        var trace = trace(List.of(a, b, c, end), change(FIRST, a, b, c, end));

        assertEquals(Set.of(), new LastEntry().attribute(trace).normalizationsFor(pairA));
    }

    @Test
    void cappedRunGrowthIgnoresGrowthBeyondTheMinimumMatchLength() {
        var longer = List.of(a, b, c, y, end);
        var otherLonger = List.of(other.get(0), other.get(1), other.get(2), token("y'", J_THROW), other.get(3));
        var trace = trace(List.of(a, b, c, x, y, end), otherLonger, longer, new Change(FIRST, longer));
        var result = new CappedRunGrowth().attribute(trace);

        assertEquals(Set.of(), result.normalizationsFor(pairA));
        assertEquals(Set.of(FIRST), result.normalizationsFor(new Correspondence("y", "y'")));
    }

    @Test
    void cappedRunGrowthCountsAPairThatIsNotComparableYetAsLengthZero() {
        var retyped = token("c", J_YIELD);
        var trace = trace(List.of(a, b, retyped, end), change(FIRST, a, b, c, end));

        assertEquals(Set.of(FIRST), new CappedRunGrowth().attribute(trace).normalizationsFor(pairC));
    }

    @Test
    void stepsPairEachNormalizationWithTheStatesAroundIt() {
        var trace = trace(List.of(a, x, b, end), change(FIRST, a, b, end), change(SECOND, a, b, end));
        var steps = trace.steps();

        assertEquals(List.of(FIRST, SECOND), steps.stream().map(NormalizationStep::normalization).toList());
        assertEquals(List.of(a, x, b, end), steps.get(0).before().leftTokens());
        assertEquals(List.of(a, b, end), steps.get(0).after().leftTokens());
    }

    @Test
    void directAttributionNamesNothingForAPairThatIsMatchedOnlyBecauseATokenWasRemoved() {
        var trace = trace(List.of(a, x, b, c, end), change(FIRST, a, b, c, end));

        assertEquals(Set.of(FIRST), new SelectionGain().attribute(trace).normalizationsFor(pairA));
        assertEquals(Set.of(), new DirectAttribution().attribute(trace).normalizationsFor(pairA));
    }

    @Test
    void directAttributionNamesTheNormalizationThatRetypedAMatchedToken() {
        var retyped = token("c", J_YIELD);
        var trace = trace(List.of(a, b, retyped, end), change(FIRST, a, b, c, end));

        assertEquals(Set.of(FIRST), new DirectAttribution().attribute(trace).normalizationsFor(pairC));
    }

    @Test
    void directAttributionWithMovesNamesTheNormalizationThatMovedAToken() {
        var trace = trace(List.of(a, b, c, end), change(FIRST, c, a, b, end));

        assertEquals(Set.of(FIRST), new DirectAttributionWithMoves().attribute(trace).normalizationsFor(pairC));
        assertEquals(Set.of(), new DirectAttribution().attribute(trace).normalizationsFor(pairC));
    }

    @Test
    void directAttributionWithMovesDoesNotNameATokenThatOnlyShiftsBecauseAnotherWasInserted() {
        var trace = trace(List.of(a, b, c, end), change(FIRST, x, a, b, c, end));

        assertEquals(Set.of(), new DirectAttributionWithMoves().attribute(trace).normalizationsFor(pairA));
    }

    @Test
    void replayAblationRejectsAStreamWhichLosesItsEnd() {
        var newEnd = token("newEnd", FILE_END);
        var trace = trace(List.of(a, b, c, end), change(FIRST, a, b, c, end, newEnd), change(SECOND, a, b, c, newEnd));
        var result = new ReplayAblation().attribute(trace);

        // Without the first step, the second one deletes the only end of the file.
        assertThrows(IllegalArgumentException.class, () -> result.normalizationsFor(pairA));
    }

    @Test
    void rejectedHistoryMakesStepsUnavailable() {
        // The history ends with a different stream than the one that was compared.
        var trace = trace(List.of(a, b, c, end), other, List.of(a, b, c, end), change(FIRST, a, b, x, end));

        assertThrows(AttributionUnavailableException.class, trace::steps);
    }

    static Token token(String identity, TokenType type) {
        var token = new Token(type, Path.of("Main.java"), 1, 1, 1, 2, 1);
        token.assignIdentity(identity);
        return token;
    }

    private static Submission submission(String name, List<Token> tokens) {
        var submission = new Submission(name, Path.of(""), true, List.of(Path.of("Main.java")), new JavaLanguage());
        submission.setTokenList(tokens);
        return submission;
    }

    private static Change change(Normalization normalization, Token... tokens) {
        return new Change(normalization, List.of(tokens));
    }

    // The compared left stream is the one after the last change.
    private MatchingTrace trace(List<Token> baseline, Change... changes) {
        return trace(baseline, other, changes[changes.length - 1].tokens(), changes);
    }

    /**
     * Compares two submissions and records a history for both. The changes only affect the left submission.
     */
    private MatchingTrace trace(List<Token> baseline, List<Token> right, List<Token> compared, Change... changes) {
        return traceOf(compare(baseline, right, compared, changes));
    }

    private MatchingTrace traceOf(JPlagComparison comparison) {
        var language = mock(NormalizableLanguage.class);
        return new ConfigurationComparisons(language, options, List.of(), List.of(comparison)).trace(comparison);
    }

    private JPlagComparison compare(List<Token> baseline, List<Token> right, List<Token> compared, Change... changes) {
        var leftRecorder = new DeltaRecorder();
        var rightRecorder = new DeltaRecorder();
        leftRecorder.initialize(() -> baseline);
        rightRecorder.initialize(() -> right);
        for (Change change : changes) {
            leftRecorder.record(change.normalization(), change::tokens);
            rightRecorder.record(change.normalization(), () -> right);
        }

        Submission leftSubmission = submissionWith("left", compared, leftRecorder.complete());
        Submission rightSubmission = submissionWith("right", right, rightRecorder.complete());
        var mapper = new TokenSequenceMapper(leftSubmission, rightSubmission);
        return new GreedyStringTiling(options, mapper).compare(leftSubmission, rightSubmission);
    }

    private static Submission submissionWith(String name, List<Token> tokens, NormalizationHistory history) {
        Submission submission = spy(submission(name, tokens));
        doReturn(Optional.of(history)).when(submission).getNormalizationHistory();
        return submission;
    }

    private record Change(Normalization normalization, List<Token> tokens) {
    }
}
