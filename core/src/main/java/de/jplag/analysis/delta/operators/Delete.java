package de.jplag.analysis.delta.operators;

import de.jplag.analysis.delta.Range;

/**
 * Deletes the elements in the specified range, shifting subsequent elements.
 * @param range the non-empty range of elements to delete
 * @param <T> the element type
 */
public record Delete<T>(Range range) implements Edit<T> {
    public Delete {
        if (range.isEmpty()) {
            throw new IllegalArgumentException("Delete range '%s' must not be empty".formatted(range));
        }
    }
}
