package de.jplag.analysis.delta.operators;

import de.jplag.analysis.delta.Range;

/**
 * Exchanges two non-overlapping ranges of elements, preserving the order within each range and leaving intervening
 * elements in their original order.
 * <p>
 * The ranges are ordered by their starting indices, regardless of the supplied order.
 * @param left the non-empty first range
 * @param right the non-empty second range
 * @param <T> the element type
 */
public record Swap<T>(Range left, Range right) implements Edit<T> {
    /**
     * Creates an edit with explicit sequence positions.
     * @param left the first range to exchange
     * @param right the second range to exchange
     * @throws IllegalArgumentException if the edit has invalid bounds or elements
     */
    public Swap {
        if (left.isEmpty() || right.isEmpty()) {
            throw new IllegalArgumentException("Swap ranges '%s' and '%s' must not be empty".formatted(left, right));
        }

        // Ensure left range is always before right
        if (left.compareTo(right) > 0) {
            var temp = left;
            left = right;
            right = temp;
        }

        if (left.overlaps(right)) {
            throw new IllegalArgumentException("Swap ranges '%s' and '%s' overlap".formatted(left, right));
        }
    }
}
