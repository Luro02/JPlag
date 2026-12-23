package de.jplag.analysis.attribution;

import com.google.auto.service.AutoService;

/**
 * Names every normalization that turned an unmatched pair into a matched one.
 * <p>
 * If the pair is lost and matched again later, both normalizations are named.
 */
@AutoService(AttributionMethod.class)
public final class SelectionGain implements AttributionMethod {
    @Override
    public AttributionResult attribute(MatchingTrace trace) {
        return pair -> trace.normalizationsWhere(step -> step.gains(pair));
    }
}
