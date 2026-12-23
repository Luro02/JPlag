package de.jplag.analysis.attribution;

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

    private static Submission withoutHistory(Submission submission) {
        return submission.copyWithTokens(submission.getTokenList());
    }
}
