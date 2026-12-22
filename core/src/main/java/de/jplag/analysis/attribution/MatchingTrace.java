package de.jplag.analysis.attribution;

import java.util.List;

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
}
