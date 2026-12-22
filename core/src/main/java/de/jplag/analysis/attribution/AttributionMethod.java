package de.jplag.analysis.attribution;

/**
 * Decides which normalizations are responsible for a token pair being matched in the comparison of two submissions.
 */
@FunctionalInterface
public interface AttributionMethod {
    /**
     * Applies the method to one comparison. Methods may defer their work until a pair is looked up in the result.
     * @param trace the evidence about the comparison
     * @return the attribution of the comparison's matched pairs
     * @throws AttributionUnavailableException if evidence the method needs cannot be computed
     */
    AttributionResult attribute(MatchingTrace trace);
}
