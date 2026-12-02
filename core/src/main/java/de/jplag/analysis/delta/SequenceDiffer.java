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

        // They are equal -> no changes
        if (prefix == before.size() && prefix == after.size()) {
            return new Delta<>(List.of());
        }

        int suffix = suffix(before, after, prefix);
        int beforeEnd = before.size() - suffix;
        int afterEnd = after.size() - suffix;

        // This will associate tokens in the before stream with tokens in the after stream that have the same identity:
        var correspondences = associate(before, after);
        var range = new Range(prefix, beforeEnd);

        var relevant = correspondences.stream()
                // Anything outside that range is guaranteed to be unchanged, therefore these associations are ignored
                .filter(correspondence -> range.contains(correspondence.beforeIndex()))
                //
                .toList();

        // Instead of only one token association, we will group sequential tokens together (the list is sorted by before
        // indices)
        var groups = groupAssociations(relevant);
        // By sorting them, we can check if the associations have been swapped, e.g. a group moved to a different location
        var afterOrder = groups.stream().sorted(Comparator.comparing(CorrespondenceGroup::after)).toList();

        // If all associations are in the same order, we can consider the ranges between them as replacements:
        if (groups.equals(afterOrder)) {
            return replaceBetweenAnchors(new DeltaBuilder<>(), before, after, range, new Range(prefix, afterEnd), relevant);
        }

        // If they are not in the same order, the process becomes more complicated.
        //
        // Operations are applied sequentially. And the indices of operations refer to the
        // current token stream.
        //
        // To construct the `after` stream from `before`, the operations happen in three phases:
        // 1. Delete all tokens from `before` that don't appear in `after`
        // 2. Move tokens to the positions matching the after
        // 3. Insert new elements at the positions they are supposed to be
        var builder = new DeltaBuilder<T>()
                //
                .deleteUnmatched(range, groups)
                //
                .reorder(prefix, groups, afterOrder);

        // This reproduces the stream after phases 1 and 2 have been applied:
        var intermediate = builder.delta().apply(before);
        // The group indices still refer to the original token stream, but they should refer to the
        // indices of the intermediate stream, this is resolved here:
        var aligned = realign(prefix, afterOrder);

        // And for now we represent the insertions as replacements, for which we can reuse the `replaceBetweenAnchors`:
        var intermediateRange = Range.withLength(prefix, aligned.size());
        var afterRange = new Range(prefix, afterEnd);
        return replaceBetweenAnchors(builder, intermediate, after, intermediateRange, afterRange, aligned);
    }

    private static List<Correspondence> realign(int prefix, Iterable<CorrespondenceGroup> groups) {
        List<Correspondence> correspondences = new ArrayList<>();
        int position = prefix;

        for (var group : groups) {
            for (int offset = 0; offset < group.before().length(); offset++) {
                correspondences.add(new Correspondence(position, group.after().start() + offset));
                position += 1;
            }
        }

        return correspondences;
    }

    private Delta<T> replaceBetweenAnchors(DeltaBuilder<T> builder, List<? extends T> before, List<? extends T> after, Range beforeRange,
            Range afterRange, SequencedCollection<Correspondence> correspondences) {
        int beforeEnd = beforeRange.end();
        int afterEnd = afterRange.end();

        for (var correspondence : correspondences.reversed()) {
            int source = correspondence.beforeIndex();
            int target = correspondence.afterIndex();

            if (!same(before.get(source), after.get(target))) {
                continue;
            }

            var sourceGap = new Range(source + 1, beforeEnd);
            var targetGap = new Range(target + 1, afterEnd);

            builder.replace(sourceGap, targetGap.subList(after));

            beforeEnd = source;
            afterEnd = target;
        }

        var sourceGap = new Range(beforeRange.start(), beforeEnd);
        var targetGap = new Range(afterRange.start(), afterEnd);

        builder.replace(sourceGap, targetGap.subList(after));

        return builder.delta();
    }

    private static final class DeltaBuilder<T> {
        private final List<Edit<T>> edits;

        private DeltaBuilder() {
            this.edits = new ArrayList<>();
        }

        private DeltaBuilder<T> replace(Range range, SequencedCollection<? extends T> replacement) {
            if (range.isEmpty()) {
                return this.insert(range.start(), replacement);
            }

            if (replacement.isEmpty()) {
                return this.delete(range);
            }

            this.edits.add(new Replace<>(range, replacement));

            return this;
        }

        private DeltaBuilder<T> insert(int position, SequencedCollection<? extends T> elements) {
            if (!elements.isEmpty()) {
                this.edits.add(new Insert<>(position, elements));
            }

            return this;
        }

        private DeltaBuilder<T> move(Range range, int destination) {
            if (range.isEmpty() || range.start() == destination) {
                return this;
            }

            this.edits.add(new Move<>(range, destination));

            return this;
        }

        private DeltaBuilder<T> swap(Range left, Range right) {
            this.edits.add(new Swap<>(left, right));

            return this;
        }

        private DeltaBuilder<T> delete(Range range) {
            if (!range.isEmpty()) {
                this.edits.add(new Delete<>(range));
            }

            return this;
        }

        // This adds delete operations for tokens that have been deleted:
        private DeltaBuilder<T> deleteUnmatched(Range range, SequencedCollection<CorrespondenceGroup> groups) {
            int end = range.end();

            for (var group : groups.reversed()) {
                this.delete(new Range(group.before().end(), end));
                end = group.before().start();
            }

            return this.delete(new Range(range.start(), end));
        }

        private DeltaBuilder<T> reorder(int prefix, List<CorrespondenceGroup> before, List<CorrespondenceGroup> after) {
            var current = new ArrayList<>(before);
            int position = prefix;

            for (int i = 0; i < after.size(); i++) {
                var expected = after.get(i);
                var actual = current.get(i);

                // The group did not move -> we don't have to add a move operation either
                if (actual.equals(expected)) {
                    position += expected.before().length();
                    continue;
                }

                // actual and expected don't match -> the group has *move*d in the streams
                //
                // we now look at which index it originally was:
                int j = current.indexOf(expected);

                // i and j identify the indices in the group list, but the operations operate on token ranges.
                //
                // The below starts from the current position, then we add the preceding groups lengths
                // (number of tokens they encompass) onto the index to obtain the token stream position:
                int start = position;
                for (int k = i; k < j; k++) {
                    start += current.get(k).before().length();
                }

                var source = Range.withLength(start, expected.before().length());

                // We now know that the current group at i should be at j, now what about the group at j?
                //
                // If that group wants to be at i, we would have a swap:
                if (actual.equals(after.get(j))) {
                    var destination = Range.withLength(position, actual.before().length());

                    swap(destination, source);
                    // operation has been recorded, so we can move it to the prefix:
                    Collections.swap(current, i, j);
                } else {
                    // Otherwise it is a movement:
                    move(source, position);
                    // operation has been recorded, so we can move it to the prefix:
                    current.add(i, current.remove(j));
                }

                position += expected.before().length();
            }

            return this;
        }

        private Delta<T> delta() {
            return new Delta<>(this.edits);
        }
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

    private boolean same(T left, T right) {
        return equivalent.test(left, right);
    }

    private boolean unchanged(T left, T right) {
        return identity.apply(left).equals(identity.apply(right)) && same(left, right);
    }

    private Map<K, Integer> correspondTokens(List<? extends T> sequence) {
        Map<K, Integer> positions = new LinkedHashMap<>();

        // Map the identity key to the index in the sequence
        for (int i = 0; i < sequence.size(); i++) {
            var key = Objects.requireNonNull(identity.apply(sequence.get(i)));
            if (positions.putIfAbsent(key, i) != null) {
                throw new IllegalStateException("Duplicate token identity: " + key);
            }
        }

        return positions;
    }

    private List<Correspondence> associate(List<? extends T> before, List<? extends T> after) {
        var source = correspondTokens(before);
        var target = correspondTokens(after);
        List<Correspondence> correspondences = new ArrayList<>();

        for (var entry : source.entrySet()) {
            var sourcePositions = entry.getValue();
            var targetPositions = target.get(entry.getKey());

            // deleted tokens do not have a correspondence
            if (targetPositions == null) {
                continue;
            }

            correspondences.add(new Correspondence(sourcePositions, targetPositions));
        }

        return correspondences;
    }

    private static List<CorrespondenceGroup> groupAssociations(List<Correspondence> correspondences) {
        List<CorrespondenceGroup> groups = new ArrayList<>();

        for (int start = 0; start < correspondences.size();) {
            // a group will contain at least one correspondence
            int end = start + 1;

            // The LinkedHashMap in associate guarantees that the list is sorted by before index of the correspondence
            while (end < correspondences.size() && correspondences.get(end - 1).precedes(correspondences.get(end))) {
                end += 1;
            }

            var first = correspondences.get(start);
            int length = end - start;

            groups.add(new CorrespondenceGroup(Range.withLength(first.beforeIndex(), length), Range.withLength(first.afterIndex(), length)));

            start = end;
        }

        return groups;
    }

    private record Correspondence(int beforeIndex, int afterIndex) {
        private boolean precedes(Correspondence other) {
            return beforeIndex + 1 == other.beforeIndex() && afterIndex + 1 == other.afterIndex();
        }
    }

    private record CorrespondenceGroup(Range before, Range after) {
    }
}
