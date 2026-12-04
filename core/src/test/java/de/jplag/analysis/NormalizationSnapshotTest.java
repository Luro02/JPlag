package de.jplag.analysis;

import static de.jplag.analysis.SubmissionCorrespondenceTest.run;
import static de.jplag.analysis.SubmissionCorrespondenceTest.snapshot;
import static de.jplag.analysis.SubmissionCorrespondenceTest.submission;
import static de.jplag.analysis.SubmissionCorrespondenceTest.withIdentity;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import de.jplag.Token;
import de.jplag.TokenType;

class NormalizationSnapshotTest {
    private static final TokenType DECLARATION_TYPE = () -> "declaration";
    private static final TokenType CALL_TYPE = () -> "call";
    private static final Path SOURCE = Path.of("fixtures", "Example.java");
    private static final SourceRegion DECLARATION = new SourceRegion(SOURCE, 2, 3, 2, 9);
    private static final SourceRegion CALL = new SourceRegion(SOURCE, 4, 1, 4, 16);
    private static final SourceRegion BLOCK = new SourceRegion(SOURCE, 6, 8, 8, 2);

    @Test
    void sameSpanOccurrencesStayDistinctAcrossReorderingAndChangesToRegionAndType() {
        var streams = streams(List.of(token(DECLARATION, "first"), token(DECLARATION, "second")),
                List.of(token(DECLARATION, "second"), token(CALL_TYPE, CALL, "first")));
        var original = streams.getFirst();
        var changed = streams.getLast();

        assertNotNull(original.getFirst().correspondenceKey());
        assertNotNull(original.get(1).correspondenceKey());
        assertEquals(original.getFirst().correspondenceKey(), changed.get(1).correspondenceKey());
        assertEquals(original.get(1).correspondenceKey(), changed.getFirst().correspondenceKey());
        assertNotEquals(original.getFirst().correspondenceKey(), original.get(1).correspondenceKey());
        assertEquals("call", changed.get(1).type());
        assertEquals(CALL, changed.get(1).region());
    }

    @Test
    void duplicateOccurrenceKeysWithinAStreamAreRejected() {
        var duplicate = List.of(token(DECLARATION, "duplicate"), token(CALL, "duplicate"));

        assertThrows(IllegalStateException.class, () -> streams(duplicate));
    }

    @Test
    void identityKeysAreRetainedWithoutUsableSourceRegions() {
        var unlocated = new Token(DECLARATION_TYPE, SOURCE.toFile(), Token.NO_VALUE, Token.NO_VALUE, Token.NO_VALUE, Token.NO_VALUE, Token.NO_VALUE);
        var streams = streams(List.of(withIdentity(unlocated, "node")), List.of(token(DECLARATION, "node")));
        var unavailable = streams.getFirst().getFirst();
        var located = streams.getLast().getFirst();

        assertNull(unavailable.region());
        assertNotNull(unavailable.correspondenceKey());
        assertEquals(unavailable.correspondenceKey(), located.correspondenceKey());
    }

    @Test
    void fileEndsKeepCorrespondenceAcrossStreams() {
        var marker = withIdentity(Token.fileEnd(SOURCE.toFile()), "file-end");
        var result = streams(List.of(marker), List.of(withIdentity(Token.fileEnd(SOURCE.toFile()), "file-end")));
        var fileEnd = result.getFirst().getFirst();

        assertTrue(fileEnd.fileEnd());
        assertNull(fileEnd.region());
        assertEquals(fileEnd.correspondenceKey(), result.getLast().getFirst().correspondenceKey());
    }

    @Test
    void tokensAbsentFromTheBaselineStillMatchAcrossLaterRuns() {
        var streams = streams(List.of(token(DECLARATION, "baseline")), List.of(token(CALL, "added")),
                List.of(token(BLOCK, "added"), token(DECLARATION, "baseline")));
        var baseline = streams.getFirst().getFirst();
        var added = streams.get(1).getFirst();
        var last = streams.getLast();

        assertNotNull(added.correspondenceKey());
        assertEquals(added.correspondenceKey(), last.getFirst().correspondenceKey());
        assertEquals(baseline.correspondenceKey(), last.get(1).correspondenceKey());
        assertNotEquals(baseline.correspondenceKey(), added.correspondenceKey());
    }

    @SafeVarargs
    private static List<List<NormalizationSnapshot.TokenData>> streams(List<Token>... tokenStreams) {
        var root = SOURCE.getParent();
        List<NormalizationSnapshot.CapturedRun> runs = new ArrayList<>();
        for (List<Token> tokens : tokenStreams) {
            runs.add(run(runs.size(), submission("submission", root, tokens)));
        }
        var submission = snapshot(runs.toArray(NormalizationSnapshot.CapturedRun[]::new)).submissions().get(root.toAbsolutePath().normalize());
        return List.copyOf(submission.streams().sequencedValues());
    }

    private static Token token(SourceRegion region, String identity) {
        return token(DECLARATION_TYPE, region, identity);
    }

    private static Token token(TokenType type, SourceRegion region, String identity) {
        return withIdentity(new Token(type, region.file().toFile(), region.startLine(), region.startColumn(), region.endLine(), region.endColumn(),
                Token.NO_VALUE), identity);
    }
}
