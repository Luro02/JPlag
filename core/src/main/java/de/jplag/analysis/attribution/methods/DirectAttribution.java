package de.jplag.analysis.attribution.methods;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;

import de.jplag.Normalization;
import de.jplag.Token;
import de.jplag.analysis.attribution.AttributionMethod;
import de.jplag.analysis.attribution.AttributionResult;
import de.jplag.analysis.attribution.MatchingTrace;
import de.jplag.analysis.attribution.NormalizationStep;
import de.jplag.analysis.delta.Delta;
import de.jplag.analysis.delta.operators.Delete;
import de.jplag.analysis.delta.operators.Edit;
import de.jplag.analysis.delta.operators.Move;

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
        return attribute(trace, edit -> !(edit instanceof Move<Token>));
    }

    /**
     * Names, for each token pair, the normalizations whose recorded edits added or changed one of its two tokens. The
     * predicate decides which edits name their normalization. An edit that it rejects is still applied to the token stream,
     * so later edits see its effect. Deletions are always applied and never passed to the predicate; they forget the
     * deleted tokens.
     * @param trace the evidence about the comparison
     * @param counts tells which edits name their normalization
     * @return the attribution of the comparison's matched pairs
     */
    static AttributionResult attribute(MatchingTrace trace, Predicate<? super Edit<Token>> counts) {
        Map<String, Set<Normalization>> left = normalizationsByToken(trace.steps(), step -> step.before().leftTokens(), NormalizationStep::leftEdits,
                counts);
        Map<String, Set<Normalization>> right = normalizationsByToken(trace.steps(), step -> step.before().rightTokens(),
                NormalizationStep::rightEdits, counts);

        return pair -> {
            Set<Normalization> result = new HashSet<>(left.getOrDefault(pair.leftId(), Set.of()));
            result.addAll(right.getOrDefault(pair.rightId(), Set.of()));

            return result;
        };
    }

    // Maps the identity of each token of one submission to the normalizations whose counted edits touched it.
    private static Map<String, Set<Normalization>> normalizationsByToken(List<? extends NormalizationStep> steps,
            Function<? super NormalizationStep, ? extends List<Token>> tokensBefore,
            Function<? super NormalizationStep, ? extends Delta<Token>> edits, Predicate<? super Edit<Token>> counts) {
        Map<String, Set<Normalization>> result = new HashMap<>();

        for (NormalizationStep step : steps) {
            recordEdits(result, step.normalization(), tokensBefore.apply(step), edits.apply(step).edits(), counts);
        }

        return result;
    }

    // Each edit refers to the stream left by the edits before it, so the stream advances with every edit, also with the
    // edits that do not count.
    private static void recordEdits(Map<String, Set<Normalization>> result, Normalization normalization, List<? extends Token> tokensBefore,
            List<? extends Edit<Token>> edits, Predicate<? super Edit<Token>> counts) {
        List<? extends Token> current = tokensBefore;

        for (Edit<Token> edit : edits) {
            List<String> affected = edit.affected(current).stream().map(Token::identity).toList();

            if (edit instanceof Delete<Token>) {
                affected.forEach(result::remove);
            } else if (counts.test(edit)) {
                affected.forEach(identity -> result.computeIfAbsent(identity, _ -> new HashSet<>()).add(normalization));
            }

            current = new Delta<>(List.of(edit)).apply(current);
        }
    }
}
