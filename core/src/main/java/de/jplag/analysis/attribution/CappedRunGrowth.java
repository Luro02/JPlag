package de.jplag.analysis.attribution;

import java.util.HashSet;
import java.util.Set;

import de.jplag.Normalization;
import de.jplag.analysis.LocalRun;

/**
 * Names every normalization that brought a pair closer to being matched by lengthening the sequence of equal tokens
 * around it, see {@link LocalRun}.
 * <p>
 * Growth beyond the length needed for a match does not count.
 */
public final class CappedRunGrowth implements AttributionMethod {
    @Override
    public AttributionResult attribute(MatchingTrace trace) {
        return pair -> {
            Set<Normalization> result = new HashSet<>();

            for (NormalizationStep step : trace.steps()) {
                int before = step.before().runLength(pair);
                if (before < trace.minimumMatchLength() && step.after().runLength(pair) > before) {
                    result.add(step.normalization());
                }
            }

            return result;
        };
    }
}
