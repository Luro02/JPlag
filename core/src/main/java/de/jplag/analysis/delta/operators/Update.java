package de.jplag.analysis.delta.operators;

/**
 * Updates an element that survives a change but is no longer equivalent to its old version, such as a token that keeps
 * its identity and gets a different type.
 * @param position the zero-based index of the element
 * @param element the new version of the element
 * @param <T> the element type
 */
public record Update<T>(int position, T element) implements Edit<T> {
}
