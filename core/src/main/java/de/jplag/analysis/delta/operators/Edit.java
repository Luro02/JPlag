package de.jplag.analysis.delta.operators;

/**
 * Represents an operation that modifies an ordered sequence of elements.
 * <p>
 * All indices and ranges refer to the sequence immediately before the operation is applied, unless specified otherwise.
 * @param <T> the element type
 */
public sealed interface Edit<T> permits Insert, Delete, Replace, Move, Swap, Permute {
}
