package de.jplag.analysis.attribution;

import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import de.jplag.Normalization;
import de.jplag.analysis.Correspondence;

/**
 * The evidence about one comparison that an {@link AttributionMethod} bases its decision on.
 * <p>
 * The recorded run is the parse that produced the compared submissions, observed before and after each normalization
 * (see {@link #steps()}).
 * <p>
 * The minimum match length is always available. {@link #steps()} throws {@link AttributionUnavailableException} if the
 * recorded run cannot be computed.
 * <p>
 * Reruns compare the submissions again with only some of the normalizations enabled. They do not use the recorded run.
 */
public interface MatchingTrace {
    /**
     * Returns how many token pairs in a row are needed for a match.
     * @return the number of consecutive token pairs required to form a match
     */
    int minimumMatchLength();

    /**
     * Returns how the comparison changed during the recorded run, one normalization at a time.
     * @return the recorded normalizations in the order they ran, each with the states of the comparison before and after it
     */
    List<NormalizationStep> steps();

    /**
     * Finds the normalizations whose recorded step meets a condition.
     * @param condition tells which steps to select
     * @return the normalizations of all recorded steps that meet the condition
     */
    default Set<Normalization> normalizationsWhere(Predicate<? super NormalizationStep> condition) {
        return steps().stream().filter(condition).map(NormalizationStep::normalization).collect(Collectors.toSet());
    }

    /**
     * Tells whether a pair is still matched when the replay ignores the recorded edits of one normalization.
     * @param pair a token pair of the original comparison
     * @param normalization a normalization of the recorded run
     * @return whether the pair is matched without the recorded edits of this normalization
     * @throws AttributionUnavailableException if the recorded run cannot be computed
     */
    boolean isMatchedWithoutEditsOf(Correspondence pair, Normalization normalization);

    /**
     * Returns the normalizations that a rerun can leave out.
     * @return the normalizations enabled for the compared submissions, in the order in which they are configured
     */
    List<Normalization> enabledNormalizations();

    /**
     * Checks whether a pair is still matched when only some of the normalizations are enabled. This can require a rerun.
     * @param pair a token pair of the original comparison
     * @param normalizations the normalizations to enable, a subset of {@link #enabledNormalizations()}. Only its content
     * matters, the configured order is kept.
     * @return whether the pair is matched when the submissions are compared with only these normalizations
     * @throws AttributionUnavailableException if the rerun needed to tell this fails
     */
    boolean isMatchedWith(Correspondence pair, Set<Normalization> normalizations);
}
