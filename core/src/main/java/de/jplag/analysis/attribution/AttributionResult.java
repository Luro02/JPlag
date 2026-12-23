package de.jplag.analysis.attribution;

import java.util.Set;

import de.jplag.Normalization;
import de.jplag.analysis.Correspondence;

/**
 * The attribution of one comparison's matched token pairs, as determined by one {@link AttributionMethod}. Each pair is
 * attributed separately; the result neither judges whole matches nor weighs normalizations against each other.
 */
@FunctionalInterface
public interface AttributionResult {
    /**
     * Determines which normalizations the match of a token pair is attributed to.
     * @param pair a token pair matched by the final comparison
     * @return the normalizations responsible for the pair being matched. An empty set means that the pair is attributed to
     * no normalization, never that the attribution could not be computed.
     * @throws AttributionUnavailableException if evidence needed for this pair cannot be computed
     */
    Set<Normalization> normalizationsFor(Correspondence pair);
}
