package de.jplag.analysis.delta;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import de.jplag.SharedTokenType;
import de.jplag.Token;
import de.jplag.analysis.delta.DeltaRecorder.HistoryEntry;
import de.jplag.analysis.delta.DeltaRecorder.NormalizationHistory;
import de.jplag.analysis.delta.DeltaRecorder.RecordedScope;
import de.jplag.analysis.delta.DeltaRecorder.TokenChange;

/**
 * Finds the named normalizations that added or changed tokens still present at the end of replay.
 */
public final class NormalizationEffects {
    private NormalizationEffects() {
    }

    /**
     * Replays a submission's history and attributes changes to tokens with unique tracked identities. Changes in nested
     * scopes belong to the enclosing normalization. Changes outside named scopes do not add a transformation name.
     * @param history the submission's completed recording
     * @param finalTokens the stream to annotate
     * @return the normalization names in replay order by token identity, or an empty map if the recording ends at a
     * different stream
     */
    public static Map<String, List<String>> from(NormalizationHistory history, List<Token> finalTokens) {
        Map<String, Set<String>> effects = new HashMap<>();
        List<Token> replayed = replay(history.baseline(), history.entries(), null, effects);
        if (effects.isEmpty() || replayed.size() != finalTokens.size()) {
            return Map.of();
        }
        for (int index = 0; index < replayed.size(); index++) {
            if (!DeltaRecorder.sameTokenValues(replayed.get(index), finalTokens.get(index))) {
                return Map.of();
            }
        }
        Map<String, List<String>> result = new HashMap<>();
        effects.forEach((identity, names) -> result.put(identity, List.copyOf(names)));
        return Map.copyOf(result);
    }

    private static List<Token> replay(List<Token> tokens, List<HistoryEntry> entries, String normalization, Map<String, Set<String>> effects) {
        for (HistoryEntry entry : entries) {
            switch (entry) {
                case RecordedScope(var name, var children) -> tokens = replay(tokens, children, normalization == null ? name : normalization,
                        effects);
                case TokenChange(var delta) -> {
                    List<Token> next = delta.apply(tokens);
                    attribute(tokens, next, normalization, effects);
                    tokens = next;
                }
            }
        }
        return tokens;
    }

    private static void attribute(List<Token> before, List<Token> after, String normalization, Map<String, Set<String>> effects) {
        Map<String, Token> previous = uniqueTrackedTokens(before);
        Map<String, Token> current = uniqueTrackedTokens(after);
        // A removed or ambiguous occurrence cannot carry attribution into a later checkpoint.
        effects.keySet().removeIf(identity -> current.get(identity) == null);
        if (normalization == null) {
            return;
        }
        current.forEach((identity, token) -> {
            Token original = previous.get(identity);
            if (token == null || original == null && previous.containsKey(identity)) {
                return;
            }
            if (original == null || !DeltaRecorder.sameTokenValues(original, token)) {
                effects.computeIfAbsent(identity, ignored -> new LinkedHashSet<>()).add(normalization);
            }
        });
    }

    private static Map<String, Token> uniqueTrackedTokens(List<Token> tokens) {
        Map<String, Token> byIdentity = new HashMap<>();
        for (Token token : tokens) {
            if (token.getType() == SharedTokenType.FILE_END) {
                continue;
            }
            token.identity().ifPresent(identity -> {
                if (token.sourceRegionIdentity().filter(identity::equals).isEmpty()) {
                    // A null value keeps an ambiguous identity distinguishable from an absent identity.
                    byIdentity.put(identity, byIdentity.containsKey(identity) ? null : token);
                }
            });
        }
        return byIdentity;
    }
}
