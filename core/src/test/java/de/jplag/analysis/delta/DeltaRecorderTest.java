package de.jplag.analysis.delta;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import de.jplag.Normalization;
import de.jplag.Token;
import de.jplag.TokenType;

class DeltaRecorderTest {
    @Test
    void normalizationsWithoutEditsShareTheLastChangedStream() {
        Token token = identifiedToken("first", () -> "statement", Path.of("Example.java"), 1);
        var recorder = new DeltaRecorder();
        recorder.initialize(List::of);
        recorder.record(() -> "insert", () -> List.of(token));
        Normalization unchanged = () -> "unchanged";
        recorder.record(unchanged, () -> List.of(token));

        var checkpoints = recorder.complete().checkpoints();

        assertEquals(3, checkpoints.size());
        assertSame(unchanged, checkpoints.getLast().normalization());
        assertEquals(List.of(token), checkpoints.get(1).tokens());
        assertSame(checkpoints.get(1).tokens(), checkpoints.getLast().tokens());
    }

    @Test
    void attributesEffectsOnlyToTheNormalizationThatMadeThem() {
        TokenType statement = () -> "statement";
        TokenType expression = () -> "expression";
        Path file = Path.of("Example.java");
        Token first = identifiedToken("first", statement, file, 1);
        Token second = identifiedToken("second", statement, file, 2);
        Token changedSecond = identifiedToken("second", expression, file, 2);
        Normalization remove = () -> "remove";
        Normalization rewrite = () -> "rewrite";
        var recorder = new DeltaRecorder();
        recorder.initialize(() -> List.of(first, second));
        recorder.record(remove, () -> List.of(second));
        recorder.record(rewrite, () -> List.of(changedSecond));

        var effects = NormalizationEffects.from(recorder.complete(), List.of(changedSecond));

        assertEquals(Map.of("second", List.of(rewrite)), effects);
    }

    @Test
    void replayPreservesIdentitiesAndChangedTokenTypes() {
        TokenType statement = () -> "statement";
        TokenType expression = () -> "expression";
        Path file = Path.of("Example.java");
        Token first = identifiedToken("first", statement, file, 1);
        Token second = identifiedToken("second", statement, file, 1);
        Token third = identifiedToken("third", statement, file, 1);
        Token changedThird = identifiedToken("third", expression, file, 1);
        var recorder = new DeltaRecorder();
        recorder.initialize(() -> List.of(first, second, third));
        recorder.record(() -> "reorder", () -> List.of(changedThird, first, second));

        var history = recorder.complete();

        var replayed = history.steps().getFirst().delta().apply(history.baseline());
        assertEquals(List.of(third.identity(), first.identity(), second.identity()), replayed.stream().map(Token::identity).toList());
        assertEquals(List.of(expression, statement, statement), replayed.stream().map(Token::getType).toList());
    }

    private static Token identifiedToken(String identity, TokenType type, Path file, int line) {
        Token token = new Token(type, file, line, 1, line, 2, 1);
        token.assignIdentity(identity);
        return token;
    }
}
