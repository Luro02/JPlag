package de.jplag.analysis.delta;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.SequencedCollection;

import de.jplag.analysis.delta.operators.Delete;
import de.jplag.analysis.delta.operators.Edit;
import de.jplag.analysis.delta.operators.Insert;
import de.jplag.analysis.delta.operators.Move;
import de.jplag.analysis.delta.operators.Update;

/**
 * Ordered edits between two versions of a sequence.
 * @param edits edits in application order
 * @param <T> the sequence element type
 */
public record Delta<T>(List<? extends Edit<T>> edits) {
    /**
     * Captures the edit list so the delta can be reused.
     * @param edits edits in application order
     */
    public Delta {
        edits = List.copyOf(edits);
    }

    /**
     * @return whether applying this delta leaves the input unchanged
     */
    public boolean isEmpty() {
        return edits.isEmpty();
    }

    /**
     * Applies the edits without modifying the input sequence.
     * @param original the sequence before the edits
     * @return the resulting sequence
     */
    public List<T> apply(SequencedCollection<? extends T> original) {
        var result = new ArrayList<T>(original);

        for (var edit : edits) {
            switch (edit) {
                case Insert(var position, var elements) -> result.addAll(position, elements);
                case Delete(var range) -> result.subList(range.start(), range.end()).clear();
                case Update(var position, var element) -> result.set(position, element);
                case Move(Range(var start, var end), var destination) -> {
                    var moved = new ArrayList<>(result.subList(start, end));
                    result.subList(start, end).clear();
                    result.addAll(destination, moved);
                }
            }
        }

        return Collections.unmodifiableList(result);
    }
}
