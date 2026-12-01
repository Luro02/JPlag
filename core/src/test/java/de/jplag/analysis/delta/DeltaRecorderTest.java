package de.jplag.analysis.delta;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import de.jplag.Token;
import de.jplag.TokenType;
import de.jplag.analysis.delta.DeltaRecorder.RecordedScope;
import de.jplag.analysis.delta.DeltaRecorder.TokenChange;

class DeltaRecorderTest {
    @Test
    void nestedScopesKeepChangesWithTheScopeThatObservedThem() {
        TokenType statement = () -> "statement";
        Path file = Path.of("Example.java");
        Token first = new Token(statement, file, 1, 1, 1, 2, 1);
        Token second = new Token(statement, file, 2, 1, 2, 2, 1);
        Token third = new Token(statement, file, 3, 1, 3, 2, 1);
        Token fileEnd = Token.fileEnd(file);

        var recorder = new DeltaRecorder();
        recorder.initialize(() -> List.of(first, second, third, fileEnd));
        recorder.beginScope("remove statements", () -> List.of(first, second, third, fileEnd));
        recorder.beginScope("remove second statement", () -> List.of(second, third, fileEnd));
        recorder.capture(() -> List.of(third, fileEnd));
        recorder.endScope();
        recorder.endScope();
        var history = recorder.complete(List.of(fileEnd));

        var outer = assertInstanceOf(RecordedScope.class, history.entries().getFirst());
        var beforeNestedScope = assertInstanceOf(TokenChange.class, outer.entries().getFirst()).delta().apply(history.baseline());
        assertEquals(List.of(second, third, fileEnd), beforeNestedScope);

        var nested = assertInstanceOf(RecordedScope.class, outer.entries().getLast());
        var afterNestedScope = assertInstanceOf(TokenChange.class, nested.entries().getFirst()).delta().apply(beforeNestedScope);
        assertEquals(List.of(third, fileEnd), afterNestedScope);

        var finalChange = assertInstanceOf(TokenChange.class, history.entries().getLast());
        assertEquals(List.of(fileEnd), finalChange.delta().apply(afterNestedScope));
    }

    @Test
    void replayPreservesIdentitiesAndChangedTokenTypes() {
        TokenType statement = () -> "statement";
        TokenType expression = () -> "expression";
        File file = new File("Example.java");
        Token first = new TrackedToken("first", statement, file);
        Token second = new TrackedToken("second", statement, file);
        Token third = new TrackedToken("third", statement, file);
        Token changedThird = new TrackedToken("third", expression, file);
        var recorder = new DeltaRecorder();
        recorder.initialize(() -> List.of(first, second, third));

        var history = recorder.complete(List.of(changedThird, first, second));

        var change = assertInstanceOf(TokenChange.class, history.entries().getFirst());
        var replayed = change.delta().apply(history.baseline());
        assertEquals(List.of(third.identity(), first.identity(), second.identity()), replayed.stream().map(Token::identity).toList());
        assertEquals(List.of(expression, statement, statement), replayed.stream().map(Token::getType).toList());
    }

    private static final class TrackedToken extends Token {
        private final String key;

        private TrackedToken(String key, TokenType type, File file) {
            super(type, file, 1, 1, 1, 2, 1);
            this.key = key;
        }

        @Override
        public Optional<String> identity() {
            return Optional.of(key);
        }
    }
}
