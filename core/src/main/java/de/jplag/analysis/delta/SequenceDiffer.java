package de.jplag.analysis.delta;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.SequencedCollection;
import java.util.function.BiPredicate;
import java.util.function.Function;

import de.jplag.analysis.delta.operators.Delete;
import de.jplag.analysis.delta.operators.Edit;
import de.jplag.analysis.delta.operators.Insert;
import de.jplag.analysis.delta.operators.Move;
import de.jplag.analysis.delta.operators.Replace;
import de.jplag.analysis.delta.operators.Swap;

record SequenceDiffer<T, K>(Function<? super T, ? extends K> identity, BiPredicate<? super T, ? super T> equivalent) {
    Delta<T> diff(List<? extends T> before, List<? extends T> after) {
        int prefix = prefix(before, after);
        if (prefix == before.size() && prefix == after.size()) {
            return new Delta<>(List.of());
        }

        int suffix = suffix(before, after, prefix);
        var source = new Range(prefix, before.size() - suffix);
        var target = new Range(prefix, after.size() - suffix);
        var matches = associate(before, after, source);
        List<Edit<T>> edits = new ArrayList<>();

        boolean reordered = isReordered(matches);
        if (reordered) {
            deleteUnmatched(edits, source, matches);
            matches.sort(Comparator.comparingInt(Correspondence::afterIndex));
            reorder(edits, prefix, matches);

            // The edited source now contains only surviving tokens, in target order.
            source = Range.withLength(prefix, matches.size());
        }

        replaceBetweenAnchors(edits, before, after, source, target, matches, reordered);
        return new Delta<>(edits);
    }

    private List<Correspondence> associate(List<? extends T> before, List<? extends T> after, Range source) {
        var beforeById = indexByIdentity(before);
        var afterById = indexByIdentity(after);
        List<Correspondence> matches = new ArrayList<>();

        for (var entry : beforeById.entrySet()) {
            int beforeIndex = entry.getValue();
            Integer afterIndex = afterById.get(entry.getKey());
            if (source.contains(beforeIndex) && afterIndex != null) {
                matches.add(new Correspondence(beforeIndex, afterIndex, matches.size()));
            }
        }

        return matches;
    }

    private Map<K, Integer> indexByIdentity(List<? extends T> sequence) {
        Map<K, Integer> indices = new LinkedHashMap<>();
        int index = 0;
        for (T element : sequence) {
            K key = Objects.requireNonNull(identity.apply(element));
            if (indices.putIfAbsent(key, index) != null) {
                throw new IllegalStateException("Duplicate token identity: " + key);
            }
            index++;
        }
        return indices;
    }

    private static boolean isReordered(List<Correspondence> matches) {
        int previous = -1;
        for (var match : matches) {
            if (match.afterIndex() < previous) {
                return true;
            }
            previous = match.afterIndex();
        }
        return false;
    }

    private static <T> void deleteUnmatched(List<Edit<T>> edits, Range source, List<Correspondence> matches) {
        int end = source.end();
        for (var match : matches.reversed()) {
            addDeletion(edits, new Range(match.beforeIndex() + 1, end));
            end = match.beforeIndex();
        }
        addDeletion(edits, new Range(source.start(), end));
    }

    private void replaceBetweenAnchors(List<Edit<T>> edits, List<? extends T> before, List<? extends T> after, Range source, Range target,
            List<Correspondence> matches, boolean reordered) {
        int sourceEnd = source.end();
        int targetEnd = target.end();

        // Work from right to left so each edit leaves the remaining coordinates valid.
        for (int i = matches.size() - 1; i >= 0; i--) {
            var match = matches.get(i);
            if (!equivalent.test(before.get(match.beforeIndex()), after.get(match.afterIndex()))) {
                continue;
            }

            int sourceIndex = reordered ? source.start() + i : match.beforeIndex();
            int targetIndex = match.afterIndex();
            addReplacement(edits, new Range(sourceIndex + 1, sourceEnd), new Range(targetIndex + 1, targetEnd).subList(after));
            sourceEnd = sourceIndex;
            targetEnd = targetIndex;
        }

        addReplacement(edits, new Range(source.start(), sourceEnd), new Range(target.start(), targetEnd).subList(after));
    }

    private static <T> void addReplacement(List<Edit<T>> edits, Range range, SequencedCollection<? extends T> replacement) {
        if (replacement.isEmpty()) {
            addDeletion(edits, range);
        } else if (range.isEmpty()) {
            edits.add(new Insert<>(range.start(), replacement));
        } else {
            edits.add(new Replace<>(range, replacement));
        }
    }

    private static <T> void addDeletion(List<? super Edit<T>> edits, Range range) {
        if (!range.isEmpty()) {
            edits.add(new Delete<>(range));
        }
    }

    private static <T> void reorder(List<? super Edit<T>> edits, int prefix, List<Correspondence> targetOrder) {
        var expectedOrder = groupConsecutiveMatches(targetOrder);
        var current = new ArrayList<>(expectedOrder);
        current.sort(Comparator.comparingInt(Group::beforeRank));

        int position = prefix;
        for (int i = 0; i < expectedOrder.size(); i++) {
            var expected = expectedOrder.get(i);
            var actual = current.get(i);
            if (!actual.equals(expected)) {
                int j = current.indexOf(expected);

                // Groups can have different lengths, so calculate the token offset in the current order.
                int start = position;
                for (int k = i; k < j; k++) {
                    start += current.get(k).length();
                }

                var source = Range.withLength(start, expected.length());
                if (actual.equals(expectedOrder.get(j))) {
                    edits.add(new Swap<>(Range.withLength(position, actual.length()), source));
                    Collections.swap(current, i, j);
                } else {
                    edits.add(new Move<>(source, position));
                    current.add(i, current.remove(j));
                }
            }

            position += expected.length();
        }
    }

    private static List<Group> groupConsecutiveMatches(List<Correspondence> targetOrder) {
        List<Group> groups = new ArrayList<>();
        for (int start = 0; start < targetOrder.size();) {
            int beforeRank = targetOrder.get(start).beforeRank();
            int end = start + 1;

            // Both orders count only surviving tokens, so unmatched tokens never split a group.
            while (end < targetOrder.size() && targetOrder.get(end).beforeRank() == beforeRank + (end - start)) {
                end++;
            }

            groups.add(new Group(beforeRank, end - start));
            start = end;
        }
        return groups;
    }

    private int prefix(List<? extends T> before, List<? extends T> after) {
        int minSize = Math.min(before.size(), after.size());
        int prefix = 0;
        for (; prefix < minSize && this.unchanged(before.get(prefix), after.get(prefix)); prefix++)
            ;

        return prefix;
    }

    private int suffix(List<? extends T> before, List<? extends T> after, int prefix) {
        int beforeEnd = before.size();
        int afterEnd = after.size();

        while (beforeEnd > prefix && afterEnd > prefix && this.unchanged(before.get(beforeEnd - 1), after.get(afterEnd - 1))) {
            beforeEnd -= 1;
            afterEnd -= 1;
        }

        return before.size() - beforeEnd;
    }

    private boolean unchanged(T left, T right) {
        return identity.apply(left).equals(identity.apply(right)) && equivalent.test(left, right);
    }

    // The rank counts only matched tokens in the changed part of the source.
    private record Correspondence(int beforeIndex, int afterIndex, int beforeRank) {
    }

    private record Group(int beforeRank, int length) {
    }
}
