package de.jplag.analysis.delta.operators;

/**
 * Remove a {@link de.jplag.Token} range and insert it in a different location in the token stream.
 */
public record Move<T>(int start, int end, int destination) implements Edit<T> {
    public Move {
        if (start < 0 || end <= start || destination < 0) {
            // TODO: more descriptive message, consider typed indices and ranges?
            throw new IllegalStateException("Invalid movement");
        }
    }
}
