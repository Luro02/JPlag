package de.jplag.analysis.attribution;

/**
 * Signals that evidence needed for an attribution cannot be computed, for example because a submission's normalization
 * history was rejected. The attribution is then unknown, which differs from attributing a pair to no normalization.
 */
public class AttributionUnavailableException extends RuntimeException {
    /**
     * Constructs a new exception with the given message and cause (if available).
     * @param message what could not be computed
     * @param cause the failure that prevented it, or null if there is no underlying exception
     */
    public AttributionUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
