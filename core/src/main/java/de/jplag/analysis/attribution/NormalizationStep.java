package de.jplag.analysis.attribution;

import de.jplag.Normalization;
import de.jplag.analysis.ComparisonCheckpoint;

/**
 * One normalization together with the state of the comparison directly before and after it.
 * @param before the state of the comparison before the normalization ran
 * @param after the state of the comparison after the normalization ran
 */
public record NormalizationStep(ComparisonCheckpoint before, ComparisonCheckpoint after) {
    /**
     * @return the normalization that ran between the two states
     */
    public Normalization normalization() {
        return after.normalization();
    }
}
