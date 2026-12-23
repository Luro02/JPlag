package de.jplag.analysis.attribution.methods;

import java.util.HashSet;
import java.util.Set;

import de.jplag.Normalization;
import de.jplag.analysis.attribution.AttributionMethod;
import de.jplag.analysis.attribution.AttributionResult;
import de.jplag.analysis.attribution.MatchingTrace;

import com.google.auto.service.AutoService;

/**
 * Names every normalization without which a pair is no longer matched, while all others stay enabled.
 * <p>
 * If two normalizations can replace each other, neither is named.
 */
@AutoService(AttributionMethod.class)
public final class LeaveOneOut implements AttributionMethod {
    @Override
    public AttributionResult attribute(MatchingTrace trace) {
        return pair -> {
            Set<Normalization> result = new HashSet<>();

            for (Normalization normalization : trace.enabledNormalizations()) {
                Set<Normalization> others = new HashSet<>(trace.enabledNormalizations());
                others.remove(normalization);
                if (!trace.isMatchedWith(pair, others)) {
                    result.add(normalization);
                }
            }

            return result;
        };
    }
}
