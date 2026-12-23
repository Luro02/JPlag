package de.jplag.analysis.delta.operators;

import java.util.List;

/**
 * Represents an operation that modifies an ordered sequence of elements.
 * <p>
 * All indices and ranges refer to the sequence immediately before the operation is applied, unless specified otherwise.
 * @param <T> the element type
 */
public sealed interface Edit<T> permits Insert, Delete, Update, Move {
    /**
     * Returns the elements that this edit inserts, deletes, updates or moves.
     * @param sequence the sequence immediately before the edit
     * @return the affected elements in order; for an update, the element before the update
     */
    List<? extends T> affected(List<? extends T> sequence);
}
