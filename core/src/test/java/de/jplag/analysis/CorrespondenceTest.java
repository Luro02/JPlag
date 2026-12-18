package de.jplag.analysis;

import static de.jplag.analysis.SubmissionCorrespondenceTest.submission;
import static de.jplag.analysis.SubmissionCorrespondenceTest.token;
import static de.jplag.java.JavaTokenType.J_ASSIGN;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import de.jplag.JPlagComparison;
import de.jplag.Match;

class CorrespondenceTest {
    @Test
    void extractsOnlyExactTilesInEitherOrientation() {
        var first = submission("first", List.of(token("a", J_ASSIGN), token("gap-a", J_ASSIGN), token("b", J_ASSIGN)));
        var second = submission("second", List.of(token("w", J_ASSIGN), token("gap-w", J_ASSIGN), token("gap-z", J_ASSIGN), token("x", J_ASSIGN)));
        var merged = new Match(0, 0, 3, 4, List.of(new Match.Tile(0, 0, 1), new Match.Tile(2, 3, 1)));
        var comparison = new JPlagComparison(first, second, List.of(merged), List.of());

        assertEquals(Set.of(new Correspondence("a", "w"), new Correspondence("b", "x")), Correspondence.fromComparison(comparison));
        assertEquals(Set.of(new Correspondence("w", "a"), new Correspondence("x", "b")), Correspondence.fromComparison(comparison, second));
    }
}
