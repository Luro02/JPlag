package de.jplag.analysis.delta;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import de.jplag.analysis.delta.operators.Edit;
import de.jplag.analysis.delta.operators.Move;
import de.jplag.analysis.delta.operators.Replace;

public record Delta<T>(List<Edit<T>> edits) {
    public Delta {
        edits = List.copyOf(edits);
    }

    public boolean isEmpty() {
        return edits.isEmpty();
    }

    public List<T> apply(List<T> original) {
        var result = new ArrayList<>(original);

        for (var edit : edits) {
            switch (edit) {
                case Replace(var start, var end, var replacement) -> {
                    result.subList(start, end).clear();
                    result.addAll(start, replacement);
                }
                case Move(var start, var end, var destination) -> {
                    var moved = new ArrayList<>(result.subList(start, end));
                    result.subList(start, end).clear();
                    result.addAll(destination, moved);
                }
            }
        }

        return Collections.unmodifiableList(result);
    }
}
