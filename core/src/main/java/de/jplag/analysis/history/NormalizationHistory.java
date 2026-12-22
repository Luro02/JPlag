package de.jplag.analysis.history;

import java.util.ArrayList;
import java.util.List;

import de.jplag.Normalization;
import de.jplag.Token;
import de.jplag.analysis.delta.Delta;

/**
 * Token history for one submission parse.
 * @param baseline the stream before any recorded normalization
 * @param steps the changes made by each normalization, in execution order
 */
public record NormalizationHistory(List<Token> baseline, List<Step> steps) {
    /**
     * Captures the baseline and steps independently of the recorder.
     * @param baseline the stream before any recorded normalization
     * @param steps the changes made by each normalization, in execution order
     */
    public NormalizationHistory {
        baseline = List.copyOf(baseline);
        steps = List.copyOf(steps);
    }

    /**
     * The changes one normalization made to the token stream.
     * @param normalization the normalization that ran
     * @param delta edits that turn the stream before the normalization into the stream after it, empty if nothing changed
     */
    public record Step(Normalization normalization, Delta<Token> delta) {
    }

    /**
     * A point in the history where the submission's token stream can be compared with another submission's stream.
     * @param normalization the normalization that just ran, or null for the baseline
     * @param tokens an immutable snapshot of the submission's token stream at this point
     */
    public record Checkpoint(Normalization normalization, List<Token> tokens) {
    }

    /**
     * Replays the baseline and the stream after each normalization. A normalization that changed nothing shares the
     * preceding checkpoint's token list. Callers can therefore recognize unchanged streams without comparing every token.
     * @return checkpoints in execution order, starting with the baseline
     */
    public List<Checkpoint> checkpoints() {
        List<Checkpoint> checkpoints = new ArrayList<>(steps.size() + 1);
        List<Token> tokens = baseline;
        checkpoints.add(new Checkpoint(null, tokens));

        for (Step step : steps) {
            if (!step.delta().isEmpty()) {
                tokens = step.delta().apply(tokens);
            }
            checkpoints.add(new Checkpoint(step.normalization(), tokens));
        }

        return List.copyOf(checkpoints);
    }
}
