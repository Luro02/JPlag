package de.jplag.analysis.attribution;

import static de.jplag.analysis.attribution.SymbolRun.X;
import static de.jplag.analysis.attribution.SymbolRun.Y;
import static de.jplag.analysis.attribution.SymbolRun.pair;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import de.jplag.ParsingException;
import de.jplag.analysis.Correspondence;
import de.jplag.exceptions.ExitException;

class ConfigurationComparisonsTest {
    @Test
    void countsPairsOfComparisonsBelowTheSimilarityThreshold() throws ExitException {
        var run = new SymbolRun(Map.of("left", "ABCXAB", "right", "ABCAB"));
        run.options = run.options.withSimilarityThreshold(0.9);
        var trace = run.traces(run.compare("left", "right")).getFirst();

        assertTrue(trace.isMatchedWith(pair("left", 0, "right", 0), Set.of(Y)));
        assertFalse(trace.isMatchedWith(pair("left", 4, "right", 3), Set.of(Y)));
    }

    @Test
    void parsesEachSubmissionOncePerConfigurationForAllComparisons() throws ExitException {
        var run = new SymbolRun(Map.of("first", "AXBYC", "second", "ABC", "third", "ABC"));
        var comparisons = List.of(run.compare("first", "second"), run.compare("first", "third"), run.compare("second", "third"));
        var traces = run.traces(comparisons.get(0), comparisons.get(1), comparisons.get(2));
        run.parsed.clear();

        for (int index = 0; index < traces.size(); index++) {
            for (Correspondence pair : Correspondence.fromComparison(comparisons.get(index))) {
                traces.get(index).isMatchedWith(pair, Set.of(X));
                traces.get(index).isMatchedWith(pair, Set.of(Y));
            }
        }

        assertEquals(List.of("first", "first", "second", "second", "third", "third"), run.parsed.stream().sorted().toList());
    }

    @Test
    void treatsASubmissionBelowTheMinimumMatchLengthAsMatchingNothing() throws ExitException {
        var run = new SymbolRun(Map.of("left", "ABC", "right", "ABC"));
        var trace = run.traces(run.compare("left", "right")).getFirst();
        run.yieldsNoTokens = (name, enabled) -> name.equals("left") && !enabled.contains(X);

        assertFalse(trace.isMatchedWith(pair("left", 0, "right", 0), Set.of(Y)));
    }

    @Test
    void isUnavailableOnlyForComparisonsWithASubmissionThatFailsToParse() throws ExitException {
        var run = new SymbolRun(Map.of("broken", "ABC", "second", "ABC", "third", "ABC"));
        var traces = run.traces(run.compare("broken", "second"), run.compare("second", "third"));
        run.parseCheck = (name, enabled) -> {
            if (name.equals("broken") && !enabled.contains(X)) {
                throw new ParsingException(Path.of(name), "broken");
            }
        };
        var broken = traces.getFirst();
        var intact = traces.getLast();

        assertThrows(AttributionUnavailableException.class, () -> broken.isMatchedWith(pair("broken", 0, "second", 0), Set.of(Y)));
        assertTrue(intact.isMatchedWith(pair("second", 0, "third", 0), Set.of(Y)));
    }

    @Test
    void isUnavailableWhenAConfigurationRunThrows() throws ExitException {
        var run = new SymbolRun(Map.of("left", "ABC", "right", "ABC"));
        var trace = run.traces(run.compare("left", "right")).getFirst();
        run.parseCheck = (_, _) -> {
            throw new IllegalStateException("crash");
        };

        assertThrows(AttributionUnavailableException.class, () -> trace.isMatchedWith(pair("left", 0, "right", 0), Set.of(Y)));
    }
}
