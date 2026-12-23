package de.jplag.analysis.attribution;

import java.util.Locale;

/**
 * Decides which normalizations are responsible for a token pair being matched in the comparison of two submissions.
 */
@FunctionalInterface
public interface AttributionMethod {
    /**
     * Returns the identifier used to select the method, such as on the command line.
     * <p>
     * By default, it is the simple class name in kebab case, so {@code LeaveOneOut} becomes {@code leave-one-out}. Renaming
     * the class therefore changes it. Lambdas and anonymous classes have no meaningful class name and must override this
     * method to be selectable.
     * @return the identifier, unique among the registered methods
     */
    default String getIdentifier() {
        // Matches the empty position before each uppercase letter except the first character, to put a hyphen there.
        return getClass().getSimpleName().replaceAll("(?<=.)(?=\\p{Lu})", "-").toLowerCase(Locale.ROOT);
    }

    /**
     * Applies the method to one comparison. Methods may defer their work until a pair is looked up in the result.
     * @param trace the evidence about the comparison
     * @return the attribution of the comparison's matched pairs
     * @throws AttributionUnavailableException if evidence the method needs cannot be computed
     */
    AttributionResult attribute(MatchingTrace trace);
}
