package de.jplag.analysis.attribution.methods;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import de.jplag.Normalization;
import de.jplag.SharedTokenType;
import de.jplag.Token;
import de.jplag.TokenType;
import de.jplag.analysis.ComparisonCheckpoint;
import de.jplag.analysis.attribution.AttributionMethod;
import de.jplag.analysis.attribution.AttributionResult;
import de.jplag.analysis.attribution.MatchingTrace;
import de.jplag.analysis.attribution.NormalizationStep;

import com.google.auto.service.AutoService;

/**
 * Names every normalization that added one of a pair's two tokens or changed its type.
 * <p>
 * If a token is removed and added again, the normalizations before the removal no longer count.
 */
@AutoService(AttributionMethod.class)
public final class DirectAttribution implements AttributionMethod {
    @Override
    public AttributionResult attribute(MatchingTrace trace) {
        Map<String, Set<Normalization>> left = normalizationsByToken(trace.steps(), ComparisonCheckpoint::leftTokens);
        Map<String, Set<Normalization>> right = normalizationsByToken(trace.steps(), ComparisonCheckpoint::rightTokens);

        return pair -> {
            Set<Normalization> result = new HashSet<>(left.getOrDefault(pair.leftId(), Set.of()));
            result.addAll(right.getOrDefault(pair.rightId(), Set.of()));

            return result;
        };
    }

    // Maps the identity of each token of one submission to the normalizations that added or retyped it.
    private static Map<String, Set<Normalization>> normalizationsByToken(List<NormalizationStep> steps,
            Function<? super ComparisonCheckpoint, ? extends List<Token>> submission) {
        Map<String, Set<Normalization>> result = new HashMap<>();

        for (NormalizationStep step : steps) {
            Map<String, TokenType> before = typesByIdentity(submission.apply(step.before()));
            Map<String, TokenType> after = typesByIdentity(submission.apply(step.after()));

            // Forget removed tokens, so that only what happens after they are added again counts.
            result.keySet().retainAll(after.keySet());
            after.forEach((identity, type) -> {
                // An added token has no type before, so it differs as well.
                if (!type.equals(before.get(identity))) {
                    result.computeIfAbsent(identity, _ -> new HashSet<>()).add(step.normalization());
                }
            });
        }

        return result;
    }

    private static Map<String, TokenType> typesByIdentity(List<? extends Token> tokens) {
        Map<String, TokenType> result = new HashMap<>();

        for (Token token : tokens) {
            if (token.getType() != SharedTokenType.FILE_END) {
                result.put(token.identity(), token.getType());
            }
        }

        return result;
    }
}
