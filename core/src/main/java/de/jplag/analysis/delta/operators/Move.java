package de.jplag.analysis.delta.operators;

import java.util.List;

import de.jplag.analysis.delta.Range;

/**
 * Moves the elements in the specified range to a different position, preserving their relative order.
 * @param range the non-empty range of elements to move
 * @param destination the zero-based insertion index after removing the range
 * @param <T> the element type
 */
public record Move<T>(Range range, int destination) implements Edit<T> {
    /**
     * Creates an edit with explicit sequence positions.
     * @param range the affected range
     * @param destination the insertion index after removal
     * @throws IllegalArgumentException if the edit has invalid bounds or elements
     */
    public Move {
        if (destination < 0) {
            throw new IllegalArgumentException("Move destination '%d' must not be negative".formatted(destination));
        }

        if (range.isEmpty()) {
            throw new IllegalArgumentException("Move range '%s' must not be empty".formatted(range));
        }
    }

    @Override
    public List<? extends T> affected(List<? extends T> sequence) {
        return range.subList(sequence);
    }
}
