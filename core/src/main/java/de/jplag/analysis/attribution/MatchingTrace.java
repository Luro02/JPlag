package de.jplag.analysis.attribution;

import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import de.jplag.Normalization;

/**
 * The evidence about one comparison that an {@link AttributionMethod} bases its decision on.
 * <p>
 * The recorded run is the parse that produced the compared submissions, observed before and after each normalization
 * (see {@link #steps()}).
 * <p>
 * The minimum match length is always available. {@link #steps()} throws {@link AttributionUnavailableException} if the
 * recorded run cannot be computed.
 */
public interface MatchingTrace {
    /**
     * @return the number of consecutive token pairs required to form a match
     */
    int minimumMatchLength();

    /**
     * @return the recorded normalizations in the order they ran, each with the states of the comparison before and after it
     */
    List<NormalizationStep> steps();

    /**
     * @param condition tells which steps to select
     * @return the normalizations of all recorded steps that meet the condition
     */
    default Set<Normalization> normalizationsWhere(Predicate<? super NormalizationStep> condition) {
        return steps().stream().filter(condition).map(NormalizationStep::normalization).collect(Collectors.toSet());
    }
}
