package de.jplag.analysis.delta.operators;

import de.jplag.analysis.delta.Range;

/**
 * Moves the elements in the specified range to a different position, preserving their relative order.
 * @param range the non-empty range of elements to move
 * @param destination the zero-based insertion index after removing the range
 * @param <T> the element type
 */
public record Move<T>(Range range, int destination) implements Edit<T> {
    public Move {
        if (destination < 0) {
            throw new IllegalArgumentException("Move destination '%d' must not be negative".formatted(destination));
        }

        if (range.isEmpty()) {
            throw new IllegalArgumentException("Move range '%s' must not be empty".formatted(range));
        }
    }
}
