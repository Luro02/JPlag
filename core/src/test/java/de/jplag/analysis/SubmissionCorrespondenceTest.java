package de.jplag.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.jplag.Submission;
import de.jplag.SubmissionSet;
import de.jplag.Token;
import de.jplag.TokenType;
import de.jplag.analysis.NormalizationSnapshot.CapturedRun;
import de.jplag.analysis.NormalizationSnapshot.Configuration;
import de.jplag.java.JavaLanguage;
import de.jplag.java.JavaTokenType;

class SubmissionCorrespondenceTest {
    private static final TokenType STATEMENT = () -> "statement";
    private static final Path FIRST_ROOT = Path.of("fixtures", "first", "submission").toAbsolutePath().normalize();
    private static final Path SECOND_ROOT = Path.of("fixtures", "second", "submission").toAbsolutePath().normalize();
    private static final Path THIRD_ROOT = Path.of("fixtures", "third", "submission").toAbsolutePath().normalize();

    @Test
    void streamsAreGroupedByNormalizedSourceRootRatherThanNameOrResultOrder() {
        var firstSubmission = submission("same", FIRST_ROOT);
        var secondSubmission = submission("same", SECOND_ROOT);
        var renamedSubmission = submission("renamed", FIRST_ROOT.resolve("nested").resolve(".."));
        renamedSubmission.setTokenList(renamedSubmission.getTokenList().reversed());
        var first = run(0, firstSubmission, secondSubmission);
        var second = run(1, submission("same", SECOND_ROOT), renamedSubmission);

        var snapshot = snapshot(first, second);

        assertEquals(List.of(FIRST_ROOT, SECOND_ROOT), List.copyOf(snapshot.submissions().keySet()));
        var firstStreams = snapshot.submissions().get(FIRST_ROOT).streams();
        assertEquals(snapshot.configurations().stream().map(NormalizationSnapshot.Configuration::id).toList(),
                List.copyOf(firstStreams.sequencedKeySet()));
        assertNotNull(firstStreams.sequencedValues().getFirst().getFirst().identity());
        assertEquals(firstStreams.sequencedValues().getFirst().getFirst().identity(), firstStreams.sequencedValues().getLast().get(1).identity());
        var secondStreams = snapshot.submissions().get(SECOND_ROOT).streams();
        assertEquals(secondStreams.sequencedValues().getFirst().getFirst().identity(),
                secondStreams.sequencedValues().getLast().getFirst().identity());
    }

    @Test
    void missingStreamsDoNotRemoveSubmissionsOrPreventMatchingLaterRuns() {
        var first = run(0, submission("first", FIRST_ROOT), submission("second", SECOND_ROOT));
        var middle = run(1, submission("first", FIRST_ROOT), submission("third", THIRD_ROOT));
        var last = run(2, submission("third", THIRD_ROOT), submission("second", SECOND_ROOT));

        var snapshot = snapshot(first, middle, last);
        var configurations = snapshot.configurations();
        var firstStreams = snapshot.submissions().get(FIRST_ROOT).streams();
        var secondStreams = snapshot.submissions().get(SECOND_ROOT).streams();
        var thirdStreams = snapshot.submissions().get(THIRD_ROOT).streams();

        assertEquals(List.of(FIRST_ROOT, SECOND_ROOT, THIRD_ROOT), List.copyOf(snapshot.submissions().keySet()));
        assertEquals(List.of(configurations.getFirst().id(), configurations.get(1).id()), List.copyOf(firstStreams.sequencedKeySet()));
        assertEquals(List.of(configurations.getFirst().id(), configurations.getLast().id()), List.copyOf(secondStreams.sequencedKeySet()));
        assertEquals(List.of(configurations.get(1).id(), configurations.getLast().id()), List.copyOf(thirdStreams.sequencedKeySet()));
        assertNotNull(thirdStreams.sequencedValues().getFirst().getFirst().identity());
        assertEquals(thirdStreams.sequencedValues().getFirst().getFirst().identity(), thirdStreams.sequencedValues().getLast().getFirst().identity());
    }

    @Test
    void capturedStreamKeepsOriginalOrderAfterSubmissionTokensAreReplaced() {
        var submission = submission("first", FIRST_ROOT);
        var originalTokens = submission.getTokenList();
        var originalRun = run(0, submission);

        submission.setTokenList(originalTokens.reversed());
        var updatedRun = run(1, submission);
        var streams = snapshot(originalRun, updatedRun).submissions().get(FIRST_ROOT).streams();
        var original = streams.firstEntry().getValue();
        var updated = streams.lastEntry().getValue();

        assertEquals(originalTokens.stream().map(token -> SourceRegion.from(token).orElseThrow()).toList(),
                original.stream().map(NormalizationSnapshot.TokenData::region).toList());
        assertNotNull(original.getFirst().identity());
        assertEquals(original.getFirst().identity(), updated.get(1).identity());
        assertEquals(original.get(1).identity(), updated.getFirst().identity());
    }

    @Test
    void javaSourceRegionsConvertInclusiveTokenEnds(@TempDir Path directory) throws Exception {
        List<String> source = List.of("package example;", "class Example {}");
        Path file = Files.write(directory.resolve("Example.java"), source);
        List<Token> tokens = new JavaLanguage().parse(Set.of(file), false);
        Token packageToken = tokens.getFirst();
        Token classEnd = tokens.stream().filter(token -> token.getType() == JavaTokenType.J_CLASS_END).findFirst().orElseThrow();

        SourceRegion packageRegion = SourceRegion.from(packageToken).orElseThrow();
        SourceRegion classEndRegion = SourceRegion.from(classEnd).orElseThrow();
        assertEquals("package", source.getFirst().substring(packageRegion.startColumn() - 1, packageRegion.endColumn() - 1));
        assertEquals("}", source.getLast().substring(classEndRegion.startColumn() - 1, classEndRegion.endColumn() - 1));
    }

    @Test
    void runSnapshotsTheOrderedNormalizationSelection() {
        List<String> selection = List.of("first", "second");
        var mutableSelection = new ArrayList<>(selection);
        var run = new Configuration("config", "config", mutableSelection, true);

        mutableSelection.clear();

        assertEquals(selection, run.normalizations());
        assertThrows(UnsupportedOperationException.class, () -> run.normalizations().clear());
    }

    static NormalizationSnapshot snapshot(CapturedRun... runs) {
        return NormalizationSnapshot.from(List.of(runs));
    }

    static CapturedRun run(int index, Submission... validSubmissions) {
        var submissions = mock(SubmissionSet.class);
        when(submissions.getSubmissions()).thenReturn(List.of(validSubmissions));
        String id = "configuration-" + index;
        return NormalizationSnapshot.capture(new Configuration(id, id, List.of(), index > 0), submissions);
    }

    private static Submission submission(String name, Path root) {
        var file = root.resolve("Main.java");
        var first = withIdentity(new Token(STATEMENT, file, 1, 1, 1, 5, Token.NO_VALUE), "first");
        var second = withIdentity(new Token(STATEMENT, file, 2, 1, 2, 5, Token.NO_VALUE), "second");
        return submission(name, root, List.of(first, second));
    }

    static Submission submission(String name, List<Token> tokens) {
        return submission(name, Path.of(""), tokens);
    }

    static Token token(String identity, TokenType type) {
        return withIdentity(new Token(type, Path.of("Main.java"), 1, 1, 1, 2, 1), identity);
    }

    static Token withIdentity(Token token, String identity) {
        token.assignIdentity(identity);
        return token;
    }

    static Submission submission(String name, Path root, List<Token> tokens) {
        var file = root.resolve("Main.java");
        var submission = new Submission(name, root, true, List.of(file), new JavaLanguage());
        submission.setTokenList(tokens);
        return submission;
    }
}
