package de.jplag.analysis.delta;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import de.jplag.Normalization;
import de.jplag.SharedTokenType;
import de.jplag.Token;
import de.jplag.analysis.history.NormalizationHistory;

/**
 * Finds the normalizations that added or changed tokens still present at the end of replay.
 */
public final class NormalizationEffects {
    private NormalizationEffects() {
    }

    /**
     * Replays a submission's history and attributes changes to tokens with unique tracked identities.
     * @param history the submission's completed recording
     * @param finalTokens the stream to annotate
     * @return the normalizations in execution order by token identity, or an empty map if the recording ends at a different
     * stream
     */
    public static Map<String, List<Normalization>> from(NormalizationHistory history, List<Token> finalTokens) {
        Map<String, Set<Normalization>> effects = new HashMap<>();
        List<Token> replayed = history.baseline();
        for (var step : history.steps()) {
            if (step.delta().isEmpty()) {
                continue;
            }
            List<Token> next = step.delta().apply(replayed);
            attribute(replayed, next, step.normalization(), effects);
            replayed = next;
        }

        if (effects.isEmpty() || replayed.size() != finalTokens.size()) {
            return Map.of();
        }
        for (int index = 0; index < replayed.size(); index++) {
            if (!DeltaRecorder.sameTokenValues(replayed.get(index), finalTokens.get(index))) {
                return Map.of();
            }
        }
        Map<String, List<Normalization>> result = new HashMap<>();
        effects.forEach((identity, normalizations) -> result.put(identity, List.copyOf(normalizations)));
        return Map.copyOf(result);
    }

    private static void attribute(Iterable<? extends Token> before, Iterable<? extends Token> after, Normalization normalization,
            Map<? super String, Set<Normalization>> effects) {
        Map<String, Token> previous = trackedTokens(before);
        Map<String, Token> current = trackedTokens(after);

        effects.keySet().retainAll(current.keySet());

        current.forEach((identity, token) -> {
            Token original = previous.get(identity);
            if (original == null || !DeltaRecorder.sameTokenValues(original, token)) {
                effects.computeIfAbsent(identity, ignored -> new LinkedHashSet<>()).add(normalization);
            }
        });
    }

    private static Map<String, Token> trackedTokens(Iterable<? extends Token> tokens) {
        Map<String, Token> byIdentity = new HashMap<>();
        for (Token token : tokens) {
            if (token.getType() != SharedTokenType.FILE_END) {
                byIdentity.put(token.identity(), token);
            }
        }
        return byIdentity;
    }
}
