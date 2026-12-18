package de.jplag.analysis;

import java.util.Map;
import java.util.Set;

/**
 * Describes which token pairs were matched at a normalization checkpoint and how the pairs matched in the final
 * comparison align at this stage.
 * @param completedScope the name of the completed top-level scope, or null for the baseline
 * @param selection all token pairs matched at this checkpoint
 * @param localRuns the local runs containing pairs from the final comparison, where such runs exist at this checkpoint
 */
public record MatchingObservation(String completedScope, Set<Correspondence> selection, Map<Correspondence, LocalRun> localRuns) {
}
