package de.jplag.analysis.attribution;

/**
 * Names every normalization that turned an unmatched pair into a matched one.
 * <p>
 * If the pair is lost and matched again later, both normalizations are named.
 */
public final class SelectionGain implements AttributionMethod {
    @Override
    public AttributionResult attribute(MatchingTrace trace) {
        return pair -> trace.normalizationsWhere(step -> !step.before().matches(pair) && step.after().matches(pair));
    }
}
