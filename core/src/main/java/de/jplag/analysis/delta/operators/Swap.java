package de.jplag.analysis.delta.operators;

import de.jplag.analysis.delta.Range;

public record Swap<T>(Range left, Range right) implements Edit<T> {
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
    }
}
