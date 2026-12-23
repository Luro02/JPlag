package de.jplag.analysis.history;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import de.jplag.Normalization;
import de.jplag.Token;
import de.jplag.analysis.delta.Delta;
import de.jplag.analysis.delta.operators.Edit;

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

    /**
     * Replays the history while ignoring the edits of one normalization.
     * @param normalization the normalization whose edits are ignored
     * @return the resulting token stream
     */
    public List<Token> tokensWithout(Normalization normalization) {
        // The positions of an edit refer to the recorded stream, so that one advances with every edit, also with the ignored
        // ones.
        List<Token> recorded = baseline;
        List<String> order = identitiesOf(baseline);
        Map<String, Token> replayedTokens = new HashMap<>(byIdentity(baseline));

        for (Step step : steps) {
            boolean ignored = step.normalization().equals(normalization);

            for (Edit<Token> edit : step.delta().edits()) {
                List<Token> next = new Delta<>(List.of(edit)).apply(recorded);

                if (!ignored) {
                    replayEdit(edit, recorded, next, order, replayedTokens);
                }
                recorded = next;
            }
        }

        return order.stream().map(replayedTokens::get).toList();
    }

    private static void replayEdit(Edit<Token> edit, List<? extends Token> recorded, List<Token> next, List<String> order,
            Map<String, Token> replayedTokens) {
        Map<String, Token> recordedTokens = byIdentity(recorded);

        // Recorded tokens which the replay lacks were inserted by the ignored normalization and must not come back.
        List<String> affected = identitiesOf(edit.affected(recorded));
        affected.removeIf(identity -> recordedTokens.containsKey(identity) && !order.contains(identity));
        order.removeAll(affected);

        // Only inserted and updated tokens are new objects. A moved one may carry an update of the ignored normalization.
        for (Token token : next) {
            if (recordedTokens.get(token.identity()) != token) {
                replayedTokens.put(token.identity(), token);
            }
        }

        // The tokens go behind the closest preceding one which the replay has, or to the start.
        List<String> nextOrder = identitiesOf(next);
        List<String> placed = new ArrayList<>(nextOrder);
        placed.retainAll(affected);
        if (!placed.isEmpty()) {
            List<String> preceding = nextOrder.subList(0, nextOrder.indexOf(placed.getFirst()));
            preceding.retainAll(new HashSet<>(order));
            int position = preceding.isEmpty() ? 0 : order.indexOf(preceding.getLast()) + 1;
            order.addAll(position, placed);
        }
    }

    private static List<String> identitiesOf(List<? extends Token> tokens) {
        return tokens.stream().map(Token::identity).collect(Collectors.toCollection(ArrayList::new));
    }

    private static Map<String, Token> byIdentity(List<? extends Token> tokens) {
        return tokens.stream().collect(Collectors.toMap(Token::identity, Function.identity()));
    }
}
