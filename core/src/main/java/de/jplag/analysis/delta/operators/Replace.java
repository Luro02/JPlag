package de.jplag.analysis.delta.operators;

import java.util.List;

/**
 * Replaces a {@link de.jplag.Token} range with another in a token stream.
 */
public record Replace<T>(int start, int end, List<T> replacement) implements Edit<T> {
    public Replace {
        if (start < 0 || end < start) {
            // TODO: more descriptive message, consider typed indices and ranges?
            throw new IllegalStateException("Invalid range");
        }
        replacement = List.copyOf(replacement);
    }
}
