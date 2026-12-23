package de.jplag.analysis.attribution.methods;

import de.jplag.analysis.attribution.AttributionMethod;
import de.jplag.analysis.attribution.AttributionResult;
import de.jplag.analysis.attribution.MatchingTrace;

import com.google.auto.service.AutoService;

/**
 * Names every normalization that added or retyped one of a pair's two tokens, or moved one of them. Unlike
 * {@link DirectAttribution}, it also names normalizations that only reordered tokens, such as sorting statements.
 * <p>
 * A token that only changes its index because other tokens were inserted before it is not moved. If a token is removed
 * and added again, the normalizations before the removal no longer count. The recorded moves come from the differ,
 * which picks the smaller of two exchanged blocks as the moved one, so the other block is not named.
 */
@AutoService(AttributionMethod.class)
public final class DirectAttributionWithMoves implements AttributionMethod {
    @Override
    public AttributionResult attribute(MatchingTrace trace) {
        return DirectAttribution.attribute(trace, _ -> true);
    }
}
