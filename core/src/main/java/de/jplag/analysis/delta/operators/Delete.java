package de.jplag.analysis.delta.operators;

import java.util.List;

import de.jplag.analysis.delta.Range;

/**
 * Deletes the elements in the specified range, shifting subsequent elements.
 * @param range the non-empty range of elements to delete
 * @param <T> the element type
 */
public record Delete<T>(Range range) implements Edit<T> {
    /**
     * Creates an edit with explicit sequence positions.
     * @param range the affected range
     * @throws IllegalArgumentException if the edit has invalid bounds or elements
     */
    public Delete {
        if (range.isEmpty()) {
            throw new IllegalArgumentException("Delete range '%s' must not be empty".formatted(range));
        }
    }

    @Override
    public List<? extends T> affected(List<? extends T> sequence) {
        return range.subList(sequence);
    }
}
