package de.jplag.analysis.delta.operators;

import java.util.List;

import de.jplag.analysis.delta.Range;

/**
 * Replaces a {@link de.jplag.Token} range with another in a token stream.
 */
public record Replace<T>(Range range, List<? extends T> replacement) implements Edit<T> {
    /**
     * Creates an edit with explicit sequence positions.
     * @param range the affected range
     * @param replacement the elements to insert in place of the range
     */
    public Replace {
        replacement = List.copyOf(replacement);
    }
}
