package de.jplag.analysis.delta.operators;

import de.jplag.analysis.delta.Range;

/**
 * Remove a {@link de.jplag.Token} range and insert it in a different location in the token stream.
 */
public record Move<T>(Range range, int destination) implements Edit<T> {
    /**
     * Creates an edit with explicit sequence positions.
     * @param range the affected range
     * @param destination the insertion index after removal
     * @throws IllegalStateException if the edit has invalid bounds or elements
     */
    public Move {
        if (destination < 0) {
            throw new IllegalStateException("Move destination %d must be a valid index".formatted(destination));
        }
    }
}
