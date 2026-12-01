package de.jplag.analysis.delta;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;

import de.jplag.NormalizationRecorder;
import de.jplag.Token;

/**
 * Builds an ordered history of token changes for one submission. Scopes group changes without altering replay order.
 */
public final class DeltaRecorder implements NormalizationRecorder {
    private final SequenceDiffer<Token, String> differ = new SequenceDiffer<>(Token::identity, DeltaRecorder::sameTokenValues);
    private final Deque<OpenScope> openScopes = new ArrayDeque<>();
    private final List<HistoryEntry> history = new ArrayList<>();

    private List<Token> baseline;
    // Only an active recording needs the preceding snapshot. The baseline also prevents reinitialization after completion.
    private List<? extends Token> previousSnapshot;

    @Override
    public void initialize(Supplier<? extends List<? extends Token>> tokenizer) {
        if (baseline != null) {
            throw new IllegalStateException("Recording is already initialized");
        }
        List<Token> snapshot = List.copyOf(tokenizer.get());
        validateIdentities(snapshot);
        baseline = snapshot;
        previousSnapshot = baseline;
    }

    @Override
    public void beginScope(String name, Supplier<? extends List<? extends Token>> tokenizer) {
        Objects.requireNonNull(name);
        capture(tokenizer);
        openScopes.addLast(new OpenScope(name, new ArrayList<>()));
    }

    @Override
    public void capture(Supplier<? extends List<? extends Token>> tokenizer) {
        requireRecording();
        appendSnapshot(List.copyOf(tokenizer.get()));
    }

    @Override
    public void endScope() {
        OpenScope scope = openScopes.pollLast();
        if (scope == null) {
            throw new IllegalStateException("No recording scope is open");
        }
        currentEntries().add(new RecordedScope(scope.name(), scope.entries()));
    }

    /**
     * Completes the history against the final token stream, including any changes after the last explicit capture.
     * @param finalTokens the token stream at the end of recording
     * @return the baseline and ordered changes needed to reconstruct the final stream
     * @throws IllegalStateException if a recording scope remains open
     */
    public NormalizationHistory complete(List<? extends Token> finalTokens) {
        requireRecording();
        if (!openScopes.isEmpty()) {
            throw new IllegalStateException("Recording scopes remain open");
        }
        appendSnapshot(List.copyOf(finalTokens));
        previousSnapshot = null;
        return new NormalizationHistory(baseline, history);
    }

    private void appendSnapshot(List<? extends Token> current) {
        validateIdentities(current);
        Delta<Token> delta = differ.diff(previousSnapshot, current);
        if (!delta.isEmpty()) {
            currentEntries().add(new TokenChange(delta));
        }
        previousSnapshot = current;
    }

    private List<HistoryEntry> currentEntries() {
        OpenScope scope = openScopes.peekLast();
        return scope == null ? history : scope.entries();
    }

    private void requireRecording() {
        if (previousSnapshot == null) {
            throw new IllegalStateException("Recording is not active");
        }
    }

    static boolean sameTokenValues(Token left, Token right) {
        // Source ranges are explicitly not included because it is permissible for source ranges to change as
        // a side-effect of normalizations without it being considered a changed token. These are only used
        // in displaying, and should not influence behavior.
        return Objects.equals(left.getType(), right.getType());
    }

    private static void validateIdentities(Iterable<? extends Token> tokens) {
        Set<String> identities = new HashSet<>();

        for (Token token : tokens) {
            String identity = token.identity();
            if (identity == null) {
                throw new IllegalStateException("Missing token identity");
            }
            if (!identities.add(identity)) {
                throw new IllegalStateException("Duplicate token identity: " + identity);
            }
        }
    }

    private record OpenScope(String name, List<HistoryEntry> entries) {
    }

    /**
     * An ordered change or nested scope in a normalization history.
     */
    public sealed interface HistoryEntry permits TokenChange, RecordedScope {
    }

    /**
     * An edit between successive observations.
     * @param delta edits that reproduce the observed change
     */
    public record TokenChange(Delta<Token> delta) implements HistoryEntry {
    }

    /**
     * History observed while one normalization was active.
     * @param name the normalization name
     * @param entries the changes and nested scopes in observation order
     */
    public record RecordedScope(String name, List<HistoryEntry> entries) implements HistoryEntry {
        /**
         * Captures the entries when the scope closes.
         * @param name the normalization name
         * @param entries the completed entries in observation order
         */
        public RecordedScope {
            entries = List.copyOf(entries);
        }
    }

    /**
     * Token history for one submission parse.
     * @param baseline the stream before recorded changes
     * @param entries the changes in observation order
     */
    public record NormalizationHistory(List<Token> baseline, List<HistoryEntry> entries) {
        /**
         * Captures the baseline and entries independently of the recorder.
         * @param baseline the stream before recorded changes
         * @param entries the completed history
         */
        public NormalizationHistory {
            baseline = List.copyOf(baseline);
            entries = List.copyOf(entries);
        }
    }
}
