package de.jplag.analysis.history;

import static de.jplag.SharedTokenType.FILE_END;
import static de.jplag.java.JavaTokenType.J_ASSIGN;
import static de.jplag.java.JavaTokenType.J_RETURN;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;

import de.jplag.Normalization;
import de.jplag.Token;
import de.jplag.TokenType;
import de.jplag.analysis.delta.Delta;
import de.jplag.analysis.delta.Range;
import de.jplag.analysis.delta.operators.Delete;
import de.jplag.analysis.delta.operators.Edit;
import de.jplag.analysis.delta.operators.Insert;
import de.jplag.analysis.delta.operators.Move;
import de.jplag.analysis.delta.operators.Update;
import de.jplag.analysis.history.NormalizationHistory.Step;

class NormalizationHistoryTest {
    private static final Normalization REMOVE = () -> "remove";
    private static final Normalization ADD = () -> "add";
    private static final Normalization MOVE = () -> "move";
    private static final Normalization RETYPE = () -> "retype";
    private static final Normalization NEXT = () -> "next";

    private final Token a = token("a", J_ASSIGN);
    private final Token b = token("b", J_ASSIGN);
    private final Token d = token("d", J_ASSIGN);
    private final Token e = token("e", J_ASSIGN);
    private final Token end = token("end", FILE_END);

    @Test
    void deletedTokenStaysInPlaceWhenItsNormalizationIsIgnored() {
        var history = history(List.of(a, b, end), step(REMOVE, new Delete<>(new Range(1, 2))));

        assertEquals(List.of("a", "b", "end"), identities(history.tokensWithout(REMOVE)));
    }

    @Test
    void insertionIsPlacedBehindTheClosestTokenThatTheReplayStillHas() {
        // ADD inserts d behind a, and NEXT inserts e behind d. Ignoring ADD leaves d out, so e goes behind a.
        var history = history(List.of(a, b, end), step(ADD, new Insert<>(1, List.of(d))), step(NEXT, new Insert<>(2, List.of(e))));

        assertEquals(List.of("a", "e", "b", "end"), identities(history.tokensWithout(ADD)));
    }

    @Test
    void movingAnIgnoredInsertionAddsNothing() {
        // ADD inserts d, then MOVE moves d to the end. Ignoring ADD must not bring d back.
        var history = history(List.of(a, b, end), step(ADD, new Insert<>(1, List.of(d))), step(MOVE, new Move<>(new Range(1, 2), 2)));

        assertEquals(List.of("a", "b", "end"), identities(history.tokensWithout(ADD)));
    }

    @Test
    void movingATokenDoesNotBringBackAnIgnoredUpdate() {
        // RETYPE changes the type of b, then MOVE moves b. Ignoring RETYPE keeps b with its original type.
        var history = history(List.of(a, b, token("c", J_ASSIGN), end), step(RETYPE, new Update<>(1, token("b", J_RETURN))),
                step(MOVE, new Move<>(new Range(1, 2), 2)));

        var result = history.tokensWithout(RETYPE);

        assertEquals(List.of("a", "c", "b", "end"), identities(result));
        assertEquals(J_ASSIGN, result.get(2).getType());
    }

    private static Step step(Normalization normalization, Edit<Token> edit) {
        return new Step(normalization, new Delta<>(List.of(edit)));
    }

    private static NormalizationHistory history(List<Token> baseline, Step... steps) {
        return new NormalizationHistory(baseline, List.of(steps));
    }

    private static List<String> identities(List<Token> tokens) {
        return tokens.stream().map(Token::identity).toList();
    }

    private static Token token(String identity, TokenType type) {
        var token = new Token(type, Path.of("Main.java"), 1, 1, 1, 2, 1);
        token.assignIdentity(identity);
        return token;
    }
}
