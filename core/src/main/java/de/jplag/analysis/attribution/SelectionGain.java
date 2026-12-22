package de.jplag.analysis.attribution;

import java.util.HashSet;
import java.util.Set;

import de.jplag.Normalization;

/**
 * Names every normalization that turned an unmatched pair into a matched one.
 * <p>
 * If the pair is lost and matched again later, both normalizations are named.
 */
public final class SelectionGain implements AttributionMethod {
    @Override
    public AttributionResult attribute(MatchingTrace trace) {
        return pair -> {
            Set<Normalization> result = new HashSet<>();

            for (NormalizationStep step : trace.steps()) {
                if (!step.before().matches(pair) && step.after().matches(pair)) {
                    result.add(step.normalization());
                }
            }

            return result;
        };
    }
}
