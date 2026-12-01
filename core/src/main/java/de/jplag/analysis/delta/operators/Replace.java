package de.jplag.analysis.delta.operators;

import java.util.List;

/**
 * Replaces a {@link de.jplag.Token} range with another in a token stream.
 */
public record Replace<T>(int start, int end, List<T> replacement) implements Edit<T> {
    /**
     * Creates an edit with explicit sequence positions.
     * @param start the inclusive start of the affected range
     * @param end the exclusive end of the affected range
     * @param replacement the elements to insert in place of the range
     * @throws IllegalStateException if the edit has invalid bounds or elements
     */
    public Replace {
        if (start < 0 || end < start) {
            // TODO: more descriptive message, consider typed indices and ranges?
            throw new IllegalStateException("Invalid range");
        }
        replacement = List.copyOf(replacement);
    }
}
