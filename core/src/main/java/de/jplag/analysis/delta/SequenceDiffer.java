package de.jplag.analysis.delta;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiPredicate;
import java.util.function.Function;

import de.jplag.analysis.delta.operators.Delete;
import de.jplag.analysis.delta.operators.Edit;
import de.jplag.analysis.delta.operators.Insert;
import de.jplag.analysis.delta.operators.Move;
import de.jplag.analysis.delta.operators.Update;

record SequenceDiffer<T, K>(Function<? super T, ? extends K> identity, BiPredicate<? super T, ? super T> equivalent) {
    Delta<T> diff(List<? extends T> before, List<? extends T> after) {
        int prefix = prefix(before, after);
        if (prefix == before.size() && prefix == after.size()) {
            return new Delta<>(List.of());
        }

        int suffix = suffix(before, after, prefix);
        var source = new Range(prefix, before.size() - suffix);
        var target = new Range(prefix, after.size() - suffix);
        var matches = associate(before, after, source, target);
        List<Edit<T>> edits = new ArrayList<>();

        deleteUnmatched(edits, source, matches);
        matches.sort(Comparator.comparingInt(Correspondence::afterIndex));
        reorder(edits, prefix, matches);

        // Only the surviving elements remain, in target order.
        insertUnmatched(edits, after, target, matches);
        for (var match : matches) {
            T changed = after.get(match.afterIndex());
            if (!equivalent.test(before.get(match.beforeIndex()), changed)) {
                edits.add(new Update<>(match.afterIndex(), changed));
            }
        }
        return new Delta<>(edits);
    }

    private List<Correspondence> associate(List<? extends T> before, List<? extends T> after, Range source, Range target) {
        // Unique identities in the unchanged prefix and suffix are already paired.
        Map<K, Integer> afterById = HashMap.newHashMap(target.length());
        for (int index = target.start(); index < target.end(); index++) {
            afterById.put(identity.apply(after.get(index)), index);
        }

        List<Correspondence> matches = new ArrayList<>();

        for (int index = source.start(); index < source.end(); index++) {
            Integer afterIndex = afterById.get(identity.apply(before.get(index)));
            if (afterIndex != null) {
                matches.add(new Correspondence(index, afterIndex, matches.size()));
            }
        }

        return matches;
    }

    private static <T> void deleteUnmatched(List<Edit<T>> edits, Range source, List<Correspondence> matches) {
        int end = source.end();
        for (var match : matches.reversed()) {
            addDeletion(edits, new Range(match.beforeIndex() + 1, end));
            end = match.beforeIndex();
        }
        addDeletion(edits, new Range(source.start(), end));
    }

    private static <T> void insertUnmatched(List<Edit<T>> edits, List<? extends T> after, Range target, List<Correspondence> targetOrder) {
        // Working left to right, everything before a gap is already final, so target indices are insertion positions.
        int start = target.start();
        for (var match : targetOrder) {
            addInsertion(edits, start, new Range(start, match.afterIndex()).subList(after));
            start = match.afterIndex() + 1;
        }
        addInsertion(edits, start, new Range(start, target.end()).subList(after));
    }

    private static <T> void addInsertion(List<? super Edit<T>> edits, int position, List<? extends T> elements) {
        if (!elements.isEmpty()) {
            edits.add(new Insert<>(position, elements));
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

        // A longest increasing subsequence never contains only part of a group, so its first rank decides.
        var stationary = longestIncreasingRanks(targetOrder);

        Group predecessor = null;
        for (var group : expectedOrder) {
            if (!stationary.get(group.beforeRank())) {
                int index = current.indexOf(group);

                // Groups can have different lengths, so calculate the token offset in the current order.
                int start = prefix + length(current.subList(0, index));
                current.remove(index);

                // Stationary and already moved groups are in target order. Placing this group behind its predecessor keeps it so.
                int destinationGroupIndex = predecessor == null ? 0 : current.indexOf(predecessor) + 1;
                int destinationTokenOffset = prefix + length(current.subList(0, destinationGroupIndex));
                edits.add(new Move<>(Range.withLength(start, group.length()), destinationTokenOffset));
                current.add(destinationGroupIndex, group);
            }

            predecessor = group;
        }
    }

    private static BitSet longestIncreasingRanks(List<Correspondence> targetOrder) {
        // tails stores the smallest ending rank seen for each increasing subsequence length, starting at length 1.
        int[] tails = new int[targetOrder.size()];
        int[] predecessors = new int[targetOrder.size()];
        int longest = 0;

        for (var match : targetOrder) {
            int rank = match.beforeRank();
            // Ranks are distinct, so the binary search never finds the current rank.
            // Its insertion point is the length of the increasing subsequence this rank extends.
            int index = -Arrays.binarySearch(tails, 0, longest, rank) - 1;
            predecessors[rank] = index == 0 ? -1 : tails[index - 1];
            tails[index] = rank;
            longest = Math.max(longest, index + 1);
        }

        var ranks = new BitSet();
        for (int rank = longest == 0 ? -1 : tails[longest - 1]; rank >= 0; rank = predecessors[rank]) {
            ranks.set(rank);
        }
        return ranks;
    }

    private static int length(List<Group> groups) {
        return groups.stream().mapToInt(Group::length).sum();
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
