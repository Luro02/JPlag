package de.jplag.analysis;

import static de.jplag.analysis.SubmissionCorrespondenceTest.token;
import static de.jplag.java.JavaTokenType.J_ASSIGN;
import static de.jplag.java.JavaTokenType.J_RETURN;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import de.jplag.SharedTokenType;

class LocalRunAnalysisTest {
    @Test
    void excludedTokensInterruptAnOtherwiseEqualRun() {
        var left = List.of(token("a", J_ASSIGN), token("b", J_RETURN), token("end", SharedTokenType.FILE_END), token("c", J_RETURN));
        var right = List.of(token("w", J_ASSIGN), token("x", J_RETURN), token("stop", SharedTokenType.FILE_END), token("y", J_RETURN));
        var first = new Correspondence("a", "w");
        var second = new Correspondence("b", "x");
        var excluded = new Correspondence("end", "stop");
        var last = new Correspondence("c", "y");

        var runs = new LocalRunAnalysis(left, right).analyze(Set.of(first, second, excluded, last));

        var shared = new LocalRun(first, second, 2);
        assertEquals(Map.of(first, shared, second, shared, last, new LocalRun(last, last, 1)), runs);
    }

    @Test
    void omitsPairsWithMissingTokensOrUnequalTypes() {
        var left = List.of(token("a", J_ASSIGN), token("b", J_RETURN));
        var right = List.of(token("w", J_ASSIGN), token("x", J_ASSIGN));
        var matching = new Correspondence("a", "w");
        var targets = Set.of(matching, new Correspondence("missing", "w"), new Correspondence("a", "missing"), new Correspondence("b", "x"));

        assertEquals(Map.of(matching, new LocalRun(matching, matching, 1)), new LocalRunAnalysis(left, right).analyze(targets));
    }

    @Test
    void findsOverlappingRunsWithDifferentPartners() {
        var left = List.of(token("a", J_ASSIGN), token("b", J_RETURN), token("c", J_ASSIGN), token("d", J_RETURN), token("e", J_ASSIGN));
        var right = List.of(token("w", J_ASSIGN), token("x", J_RETURN), token("y", J_ASSIGN), token("z", J_RETURN));
        var first = new Correspondence("a", "w");
        var second = new Correspondence("c", "y");
        var alternative = new Correspondence("c", "w");

        var runs = new LocalRunAnalysis(left, right).analyze(Set.of(first, second, alternative));

        var shared = new LocalRun(first, new Correspondence("d", "z"), 4);
        var overlapping = new LocalRun(alternative, new Correspondence("e", "y"), 3);
        assertEquals(Map.of(first, shared, second, shared, alternative, overlapping), runs);
    }
}
