package de.jplag.analysis.delta.operators;

import java.util.List;
import java.util.SequencedCollection;

import de.jplag.analysis.delta.Range;

/**
 * Replaces the elements in the specified range with the given elements, preserving the replacement order and adjusting
 * subsequent indices.
 * @param range the non-empty range of elements to replace
 * @param replacement the non-empty sequence of replacement elements, defensively copied in encounter order
 * @param <T> the element type
 */
public record Replace<T>(Range range, SequencedCollection<? extends T> replacement) implements Edit<T> {
    public Replace {
        if (range.isEmpty()) {
            throw new IllegalArgumentException("Replace range '%s' must not be empty");
        }

        if (replacement.isEmpty()) {
            throw new IllegalArgumentException("Replace elements must not be empty");
        }

        replacement = List.copyOf(replacement);
    }
}
