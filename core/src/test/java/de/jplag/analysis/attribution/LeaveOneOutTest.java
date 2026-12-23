package de.jplag.analysis.attribution;

import static de.jplag.analysis.attribution.SymbolRun.ALIAS_X;
import static de.jplag.analysis.attribution.SymbolRun.X;
import static de.jplag.analysis.attribution.SymbolRun.Y;
import static de.jplag.analysis.attribution.SymbolRun.pair;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import de.jplag.JPlagComparison;
import de.jplag.Submission;
import de.jplag.analysis.attribution.methods.LeaveOneOut;
import de.jplag.analysis.attribution.methods.LeaveOneOutOrLastEntry;
import de.jplag.analysis.attribution.methods.ReplayAblation;
import de.jplag.analysis.attribution.methods.SelectionGain;
import de.jplag.exceptions.ExitException;

class LeaveOneOutTest {
    @Test
    void worksWhenTheRecordedHistoryIsRejected() throws ExitException {
        var run = new SymbolRun(Map.of("left", "AXBYC", "right", "ABC"));
        var recorded = run.compare("left", "right");
        // Copies with replaced tokens have no history.
        var withoutHistory = new JPlagComparison(withoutHistory(recorded.firstSubmission()), withoutHistory(recorded.secondSubmission()),
                recorded.matches(), List.of());
        var trace = run.traces(withoutHistory).getFirst();
        var pair = pair("left", 0, "right", 0);

        assertEquals(Set.of(X, Y), new LeaveOneOut().attribute(trace).normalizationsFor(pair));
        assertThrows(AttributionUnavailableException.class, () -> new SelectionGain().attribute(trace).normalizationsFor(pair));
    }

    @Test
    void leaveOneOutOrLastEntryKeepsALeaveOneOutAnswer() throws ExitException {
        var run = new SymbolRun(Map.of("left", "AXBYC", "right", "ABC"));
        var trace = run.traces(run.compare("left", "right")).getFirst();
        var result = new LeaveOneOutOrLastEntry().attribute(trace);

        // Last entry alone would name only Y, the normalization that completes the match.
        assertEquals(Set.of(X, Y), result.normalizationsFor(pair("left", 0, "right", 0)));
    }

    @Test
    void leaveOneOutOrLastEntryFallsBackWhenTwoNormalizationsEachProduceTheMatch() throws ExitException {
        var run = new SymbolRun(Map.of("left", "AXBC", "right", "ABC"));
        run.normalizations = List.of(X, ALIAS_X);
        var trace = run.traces(run.compare("left", "right")).getFirst();
        var result = new LeaveOneOutOrLastEntry().attribute(trace);

        // Leave-one-out names nothing, because removing either X or its alias alone still matches the pair.
        assertEquals(Set.of(X), result.normalizationsFor(pair("left", 0, "right", 0)));
    }

    @Test
    void replayAblationNamesBothRemovalsWithoutParsingTheSubmissionsAgain() throws ExitException {
        var run = new SymbolRun(Map.of("left", "AXBYC", "right", "ABC"));
        var trace = run.traces(run.compare("left", "right")).getFirst();
        var pair = pair("left", 0, "right", 0);

        assertEquals(Set.of(X, Y), new ReplayAblation().attribute(trace).normalizationsFor(pair));
        // Only the compared run has parsed the two submissions.
        assertEquals(2, run.parsed.size());
    }

    @Test
    void replayAblationNamesTheNormalizationWhoseRecordedChangeTheMatchNeeds() throws ExitException {
        var run = new SymbolRun(Map.of("left", "AXBC", "right", "ABC"));
        run.normalizations = List.of(X, ALIAS_X);
        var trace = run.traces(run.compare("left", "right")).getFirst();
        var pair = pair("left", 0, "right", 0);

        // X removed the token, so its alias recorded no change. A new parse without X would still remove it.
        assertEquals(Set.of(X), new ReplayAblation().attribute(trace).normalizationsFor(pair));
        assertEquals(Set.of(), new LeaveOneOut().attribute(trace).normalizationsFor(pair));
    }

    private static Submission withoutHistory(Submission submission) {
        return submission.copyWithTokens(submission.getTokenList());
    }
}
