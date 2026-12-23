package de.jplag.analysis.attribution;

import de.jplag.Normalization;
import de.jplag.Token;
import de.jplag.analysis.ComparisonCheckpoint;
import de.jplag.analysis.Correspondence;
import de.jplag.analysis.delta.Delta;

/**
 * One normalization together with the state of the comparison directly before and after it.
 * @param before the state of the comparison before the normalization ran
 * @param after the state of the comparison after the normalization ran
 * @param leftEdits the edits that turn the left submission's stream before the normalization into the stream after it,
 * applied in order; each edit refers to the stream left by the edits before it
 * @param rightEdits the same for the right submission
 */
public record NormalizationStep(ComparisonCheckpoint before, ComparisonCheckpoint after, Delta<Token> leftEdits, Delta<Token> rightEdits) {
    /**
     * Returns the normalization that this step describes.
     * @return the normalization that ran between the two states
     */
    public Normalization normalization() {
        return after.normalization();
    }

    /**
     * Checks whether the pair became matched through this normalization.
     * @param pair a token pair of the original comparison
     * @return whether the pair is matched after the normalization but was not before it
     */
    public boolean gains(Correspondence pair) {
        return !before.matches(pair) && after.matches(pair);
    }
}
