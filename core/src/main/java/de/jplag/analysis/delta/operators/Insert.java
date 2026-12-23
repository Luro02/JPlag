package de.jplag.analysis.delta.operators;

import java.util.List;
import java.util.SequencedCollection;

/**
 * Inserts a non-empty sequence of elements at the specified position, preserving their order and shifting subsequent
 * elements.
 * @param position the zero-based insertion index
 * @param elements the elements to insert, defensively copied in encounter order
 * @param <T> the element type
 */
public record Insert<T>(int position, SequencedCollection<? extends T> elements) implements Edit<T> {
    /**
     * Creates an edit with explicit sequence positions.
     * @param position the insertion index
     * @param elements the elements to insert
     * @throws IllegalArgumentException if the edit has invalid bounds or elements
     */
    public Insert {
        if (position < 0) {
            throw new IllegalArgumentException("Insert position '%d' must not be negative".formatted(position));
        }

        if (elements.isEmpty()) {
            throw new IllegalArgumentException("Insert elements must not be empty");
        }

        elements = List.copyOf(elements);
    }

    @Override
    public List<? extends T> affected(List<? extends T> sequence) {
        return List.copyOf(elements);
    }
}
