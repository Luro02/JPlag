package de.jplag.analysis.history;

import java.util.ArrayList;
import java.util.List;

import de.jplag.Token;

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

    /**
     * A point in the history where the submission's token stream can be compared with another submission's stream.
     * @param completedScope the name of the top-level scope that just ended, or null for the baseline
     * @param tokens the submission's token stream at this point
     */
    public record Checkpoint(String completedScope, List<Token> tokens) {
        /**
         * Copies the list so later changes to its order or contents cannot affect this checkpoint.
         * @param completedScope the completed scope name, or null for the baseline
         * @param tokens the tokens to retain in their current order
         */
        public Checkpoint {
            tokens = List.copyOf(tokens);
        }
    }

    /**
     * Replays the baseline and the stream after each named top-level scope.
     * @return checkpoints in history order
     * @throws IllegalStateException if a top-level change occurs outside a named scope
     */
    public List<Checkpoint> checkpoints() {
        List<Checkpoint> checkpoints = new ArrayList<>();
        List<Token> tokens = baseline;
        checkpoints.add(new Checkpoint(null, tokens));

        for (HistoryEntry entry : entries) {
            switch (entry) {
                case RecordedScope scope -> {
                    tokens = scope.apply(tokens);
                    checkpoints.add(new Checkpoint(scope.name(), tokens));
                }
                case TokenChange ignored -> throw new IllegalStateException(
                        "Normalization history has top-level token change without associated normalization");
            }
        }

        return List.copyOf(checkpoints);
    }
}
