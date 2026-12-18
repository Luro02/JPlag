package de.jplag.analysis.delta;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;

import de.jplag.Token;
import de.jplag.TokenType;
import de.jplag.analysis.history.RecordedScope;
import de.jplag.analysis.history.TokenChange;

class DeltaRecorderTest {
    @Test
    void nestedScopesWithoutEditsShareTheLastChangedStream() {
        Token token = identifiedToken("first", () -> "statement", Path.of("Example.java"), 1);
        var recorder = new DeltaRecorder();
        recorder.initialize(List::of);
        recorder.beginScope("insert", List::of);
        recorder.capture(() -> List.of(token));
        recorder.endScope();
        recorder.beginScope("outer", () -> List.of(token));
        recorder.beginScope("inner", () -> List.of(token));
        recorder.endScope();
        recorder.endScope();

        var checkpoints = recorder.complete(List.of(token)).checkpoints();
        assertEquals("outer", checkpoints.getLast().completedScope());
        assertEquals(List.of(token), checkpoints.get(1).tokens());
        assertSame(checkpoints.get(1).tokens(), checkpoints.getLast().tokens());
    }

    @Test
    void rejectsTrailingUnscopedChangeWhenBuildingCheckpoints() {
        var recorder = new DeltaRecorder();
        recorder.initialize(List::of);
        recorder.beginScope("move", List::of);
        recorder.endScope();
        var added = identifiedToken("added", () -> "statement", Path.of("Example.java"), 1);
        var history = recorder.complete(List.of(added));

        assertThrows(IllegalStateException.class, history::checkpoints);
    }

    @Test
    void nestedScopesKeepChangesWithTheScopeThatObservedThem() {
        TokenType statement = () -> "statement";
        Path file = Path.of("Example.java");
        Token first = identifiedToken("first", statement, file, 1);
        Token second = identifiedToken("second", statement, file, 2);
        Token third = identifiedToken("third", statement, file, 3);
        Token fileEnd = Token.fileEnd(file);
        fileEnd.assignIdentity("file-end");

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

        assertEquals(List.of(first, second, third, fileEnd), history.baseline());
        var afterOuterScope = outer.apply(history.baseline());
        assertEquals(List.of(third, fileEnd), afterOuterScope);

        var finalChange = assertInstanceOf(TokenChange.class, history.entries().getLast());
        var replayed = finalChange.apply(afterOuterScope);
        assertEquals(List.of(fileEnd.identity()), replayed.stream().map(Token::identity).toList());
        assertEquals(List.of(fileEnd.getType()), replayed.stream().map(Token::getType).toList());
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

        var history = recorder.complete(List.of(changedThird, first, second));

        assertEquals(1, history.entries().size());
        var change = assertInstanceOf(TokenChange.class, history.entries().getFirst());
        var replayed = change.apply(history.baseline());
        assertEquals(List.of(third.identity(), first.identity(), second.identity()), replayed.stream().map(Token::identity).toList());
        assertEquals(List.of(expression, statement, statement), replayed.stream().map(Token::getType).toList());
    }

    private static Token identifiedToken(String identity, TokenType type, Path file, int line) {
        Token token = new Token(type, file, line, 1, line, 2, 1);
        token.assignIdentity(identity);
        return token;
    }
}
