package de.jplag.analysis.attribution;

import java.util.Set;

import com.google.auto.service.AutoService;

/**
 * Names the last normalization that turned an unmatched pair into a matched one.
 * <p>
 * A pair that is matched from the start and never lost is attributed to no normalization.
 */
@AutoService(AttributionMethod.class)
public final class LastEntry implements AttributionMethod {
    @Override
    public AttributionResult attribute(MatchingTrace trace) {
        return pair -> {
            for (NormalizationStep step : trace.steps().reversed()) {
                if (step.gains(pair)) {
                    return Set.of(step.normalization());
                }
            }

            return Set.of();
        };
    }
}
