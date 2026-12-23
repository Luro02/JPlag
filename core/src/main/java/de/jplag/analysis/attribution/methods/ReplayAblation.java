package de.jplag.analysis.attribution.methods;

import de.jplag.analysis.attribution.AttributionMethod;
import de.jplag.analysis.attribution.AttributionResult;
import de.jplag.analysis.attribution.MatchingTrace;

import com.google.auto.service.AutoService;

/**
 * Names every normalization without whose recorded edits a pair is no longer matched.
 * <p>
 * Unlike {@link LeaveOneOut}, it does not see effects that only show when the submissions are parsed again without the
 * normalization.
 */
@AutoService(AttributionMethod.class)
public final class ReplayAblation implements AttributionMethod {
    @Override
    public AttributionResult attribute(MatchingTrace trace) {
        return pair -> trace.normalizationsWhere(step -> !trace.isMatchedWithoutEditsOf(pair, step.normalization()));
    }
}
