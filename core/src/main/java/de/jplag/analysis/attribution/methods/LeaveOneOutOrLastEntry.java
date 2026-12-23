package de.jplag.analysis.attribution.methods;

import java.util.Set;

import de.jplag.Normalization;
import de.jplag.analysis.attribution.AttributionMethod;
import de.jplag.analysis.attribution.AttributionResult;
import de.jplag.analysis.attribution.MatchingTrace;

import com.google.auto.service.AutoService;

/**
 * Names what {@link LeaveOneOut} names, or what {@link LastEntry} names if leave-one-out names nothing.
 * <p>
 * Leave-one-out names nothing, for example, if two normalizations can replace each other.
 */
@AutoService(AttributionMethod.class)
public final class LeaveOneOutOrLastEntry implements AttributionMethod {
    @Override
    public AttributionResult attribute(MatchingTrace trace) {
        AttributionResult leaveOneOut = new LeaveOneOut().attribute(trace);
        AttributionResult lastEntry = new LastEntry().attribute(trace);

        return pair -> {
            Set<Normalization> result = leaveOneOut.normalizationsFor(pair);
            return result.isEmpty() ? lastEntry.normalizationsFor(pair) : result;
        };
    }
}
