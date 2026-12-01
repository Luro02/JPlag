package de.jplag.analysis.delta;

import java.util.List;
import java.util.Optional;
import java.util.function.BiPredicate;
import java.util.function.Function;

import de.jplag.analysis.delta.operators.Replace;

/**
 * Describes a sequence change as a replacement between its unchanged prefix and suffix.
 */
record SequenceDiffer<T, K>(Function<? super T, ? extends Optional<K>> identity, BiPredicate<? super T, ? super T> equivalent) {
    Delta<T> diff(List<T> before, List<T> after) {
        int prefix = 0;
        int sharedSize = Math.min(before.size(), after.size());
        while (prefix < sharedSize && this.unchanged(before.get(prefix), after.get(prefix))) {
            prefix++;
        }
        if (prefix == before.size() && prefix == after.size()) {
            return new Delta<>(List.of());
        }

        int beforeEnd = before.size();
        int afterEnd = after.size();
        while (beforeEnd > prefix && afterEnd > prefix && this.unchanged(before.get(beforeEnd - 1), after.get(afterEnd - 1))) {
            beforeEnd--;
            afterEnd--;
        }
        return new Delta<>(List.of(new Replace<>(new Range(prefix, beforeEnd), after.subList(prefix, afterEnd))));
    }

    private boolean unchanged(T left, T right) {
        return identity.apply(left).equals(identity.apply(right)) && equivalent.test(left, right);
    }
}
