package de.jplag.analysis.delta;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;

import de.jplag.Normalization;
import de.jplag.NormalizationRecorder;
import de.jplag.Token;
import de.jplag.analysis.history.NormalizationHistory;
import de.jplag.analysis.history.NormalizationHistory.Step;

/**
 * Builds the history of one submission's token changes, with one delta for each normalization.
 */
public final class DeltaRecorder implements NormalizationRecorder {
    private final SequenceDiffer<Token, String> differ = new SequenceDiffer<>(Token::identity, DeltaRecorder::sameTokenValues);
    private final List<Step> steps = new ArrayList<>();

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
    public void record(Normalization normalization, Supplier<? extends List<? extends Token>> tokenizer) {
        Objects.requireNonNull(normalization);
        requireRecording();

        List<Token> current = List.copyOf(tokenizer.get());
        validateIdentities(current);
        steps.add(new Step(normalization, differ.diff(previousSnapshot, current)));
        previousSnapshot = current;
    }

    /**
     * Ends the recording. Changes made after the last call to {@link #record} are not part of the history.
     * @return the baseline and the changes made by each recorded normalization
     * @throws IllegalStateException if the recording was not initialized or has already been completed
     */
    public NormalizationHistory complete() {
        requireRecording();
        previousSnapshot = null;
        return new NormalizationHistory(baseline, steps);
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
}
