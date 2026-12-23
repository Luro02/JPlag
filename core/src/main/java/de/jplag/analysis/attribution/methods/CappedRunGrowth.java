package de.jplag.analysis.attribution.methods;

import de.jplag.analysis.LocalRun;
import de.jplag.analysis.attribution.AttributionMethod;
import de.jplag.analysis.attribution.AttributionResult;
import de.jplag.analysis.attribution.MatchingTrace;

import com.google.auto.service.AutoService;

/**
 * Names every normalization that brought a pair closer to being matched by lengthening the sequence of equal tokens
 * around it, see {@link LocalRun}.
 * <p>
 * Growth beyond the length needed for a match does not count.
 */
@AutoService(AttributionMethod.class)
public final class CappedRunGrowth implements AttributionMethod {
    @Override
    public AttributionResult attribute(MatchingTrace trace) {
        return pair -> trace.normalizationsWhere(step -> {
            int before = step.before().runLength(pair);
            return before < trace.minimumMatchLength() && step.after().runLength(pair) > before;
        });
    }
}
