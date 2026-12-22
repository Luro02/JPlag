package de.jplag.analysis.delta;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedList;
import java.util.List;
import java.util.Random;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.jplag.analysis.delta.operators.Delete;
import de.jplag.analysis.delta.operators.Edit;
import de.jplag.analysis.delta.operators.Insert;
import de.jplag.analysis.delta.operators.Move;
import de.jplag.analysis.delta.operators.Update;

class SequenceDifferTest {
    private static final String MIXED_BEFORE = "P A B C D E F G S";
    private static final String MIXED_AFTER = "P F G A B:1 C D X S";
    private static final String REORDER_BEFORE = "A B C D E F G H I J K L";
    private static final String REORDER_AFTER = "J K C D H I A B L E F G";

    private final SequenceDiffer<Occurrence, String> differ = new SequenceDiffer<>(Occurrence::identity,
            (first, second) -> first.value() == second.value());

    @Nested
    class Correctness {
        @ParameterizedTest
        @CsvSource({"'',''", "'A B D1 D2','A B D1 D2'", "'','A B'", "'A B',''", "'B C','A B C'", "'A C','A B C'", "'A B','A B C'", "'A B C','B C'",
                "'A B C','A C'", "'A B C','A B'", "'A B C','A X C'", "'P A B C D S','P X B C Y S'"})
        void reconstructsIdenticalEmptyAndLocallyEditedStreams(String source, String target) {
            assertReplay(items(source), items(target), "Local edits");
        }

        @ParameterizedTest
        @CsvSource({"'L A B X Y C D E R','L A B C D E X Y R'", "'L A B C D R','L C D A B R'", "'L A B C D E R','L D E A B C R'",
                "'L A B M N C D R','L C D M N A B R'", "'L A B M N C D E R','L C D E M N A B R'", "'L A B C M N D E R','L D E M N A B C R'"})
        void reconstructsBlockMovesAndSwaps(String source, String target) {
            assertReplay(items(source), items(target), "Block reorder");
        }

        @Test
        void reconstructsAComplexReordering() {
            assertReplay(items(REORDER_BEFORE), items(REORDER_AFTER), "Complex reordering");
        }

        @Test
        void reconstructsMovementWithInsertionDeletionAndModification() {
            assertReplay(items(MIXED_BEFORE), items(MIXED_AFTER), "Mixed edits");
        }

        @ParameterizedTest
        @CsvSource({"'A:1 B:1','X:1 Y:1'", "'A B C','A B:1 C'", "'A B C D E','D:1 E A B C'", "'A X:1 B C','A B X:2 C'",
                "'P D1:1 A B C D2:2 S','P D1:1 D2:2 A B C S'", "'P D1:1 A B C S','P D2:2 A D1:1 B C S'", "'L A M B R','L:1 A M B X'",
                "'L A D1:1 D2:1 B R','L:1 A D1:1 D2:1 B X'"})
        void reconstructsKeysAndValuesIndependently(String source, String target) {
            assertReplay(items(source), items(target), "Identity and value");
        }

        @Test
        void diffDoesNotMutateItsInputsAndKeepsItsReplacementValues() {
            List<Occurrence> before = new LinkedList<>(items("A B C"));
            List<Occurrence> after = new ArrayList<>(items("C A X"));
            List<Occurrence> expected = List.copyOf(after);

            var delta = differ.diff(before, after);

            assertStream(items("A B C"), before, "Source input");
            assertStream(expected, after, "Target input");
            after.clear();
            assertStream(expected, delta.apply(before), "Replay after changing the target input");
        }

        @ParameterizedTest(name = "seed {0}")
        @ValueSource(longs = {9013, 14791})
        void reconstructsRandomizedStreams(long seed) {
            Random random = new Random(seed);
            for (int trial = 0; trial < 750; trial++) {
                List<Occurrence> before = IntStream.range(0, random.nextInt(50))
                        .mapToObj(index -> new Occurrence("original." + index, random.nextInt(5))).toList();
                List<Occurrence> after = new ArrayList<>(before);

                for (int operation = 0; operation < 15; operation++) {
                    switch (random.nextInt(4)) {
                        case 0 -> after.add(random.nextInt(after.size() + 1), new Occurrence("inserted." + operation, random.nextInt(5)));
                        case 1 -> {
                            if (!after.isEmpty()) {
                                after.remove(random.nextInt(after.size()));
                            }
                        }
                        case 2 -> {
                            if (!after.isEmpty()) {
                                int index = random.nextInt(after.size());
                                after.set(index, new Occurrence(after.get(index).identity(), random.nextInt(5)));
                            }
                        }
                        default -> {
                            int start = random.nextInt(after.size() + 1);
                            int end = random.nextInt(start, after.size() + 1);
                            List<Occurrence> moved = new ArrayList<>(after.subList(start, end));
                            after.subList(start, end).clear();
                            after.addAll(random.nextInt(after.size() + 1), moved);
                        }
                    }
                }

                assertReplay(before, List.copyOf(after), "Seed %d, trial %d".formatted(seed, trial));
            }
        }
    }

    @Nested
    class EditQuality {
        @Test
        void emitsNoEditsForAnEquivalentStream() {
            assertTrue(differ.diff(List.of(), List.of()).isEmpty());
            assertTrue(differ.diff(items("A B D1:1 D2:1"), items("A B D1:1 D2:1")).isEmpty());
        }

        @ParameterizedTest
        @CsvSource({"'A C','A B C',0,1,0", "'A B C','A C',1,0,0", "'A B C','A X C',1,1,0", "'A B C','A B:1 C',0,0,1"})
        void confinesLocalEditsToChangedElements(String source, String target, int removed, int inserted, int retyped) {
            var delta = differ.diff(items(source), items(target));

            assertFalse(delta.edits().stream().anyMatch(SequenceDifferTest::isReordering));
            assertEquals(new EditFootprint(removed, inserted, retyped), editFootprint(delta));
        }

        @Test
        void recordsATypeChangeOfAMovedElementAsSuch() {
            var before = items("A B C D");
            var after = items("B C D A:1");

            var delta = differ.diff(before, after);

            assertStream(after, delta.apply(before), "Type change and move");
            assertEquals(new EditFootprint(0, 0, 1), editFootprint(delta));
            assertEquals(1, movedElements(delta));
        }

        @ParameterizedTest(name = "seed {0}")
        @ValueSource(longs = {331, 3026})
        void movesAsFewElementsAsPossible(long seed) {
            Random random = new Random(seed);
            for (int trial = 0; trial < 500; trial++) {
                List<Occurrence> before = IntStream.range(0, random.nextInt(9)).mapToObj(index -> new Occurrence("element." + index, 0)).toList();
                List<Occurrence> after = new ArrayList<>(before);
                Collections.shuffle(after, random);

                var delta = differ.diff(before, after);

                assertStream(after, delta.apply(before), "Permutation " + after);
                assertEquals(before.size() - longestKeptOrder(before, after), movedElements(delta), () -> "Permutation " + after);
            }
        }

        @Test
        void movesNeighboringElementsWithOneEdit() {
            var delta = differ.diff(items("A B C D E F G"), items("C D E F G A B"));

            assertReordersOnly(delta);
            assertEquals(1, delta.edits().size());
            assertEquals(2, movedElements(delta));
        }

        @Test
        void preservesLargeUnchangedRangesBetweenDisconnectedEdits() {
            List<Occurrence> before = IntStream.range(0, 4000).mapToObj(index -> new Occurrence(Integer.toString(index), 0)).toList();
            List<Occurrence> after = new ArrayList<>(before);
            after.set(725, new Occurrence(before.get(725).identity(), 1));
            after.remove(950);
            after.add(3100, new Occurrence("new", 0));

            var delta = differ.diff(before, List.copyOf(after));

            assertFalse(delta.edits().stream().anyMatch(SequenceDifferTest::isReordering));
            assertEquals(new EditFootprint(1, 1, 1), editFootprint(delta));
        }

        @ParameterizedTest
        @CsvSource({"'L A B X Y C D E R','L A B C D E X Y R'", "'L A B C D R','L C D A B R'", "'L A B C D E R','L D E A B C R'",
                "'L A B M N C D R','L C D M N A B R'", "'L A B M N C D E R','L C D E M N A B R'"})
        void representsSimpleBlockReordersWithoutReplacementsOrExtraMoves(String source, String target) {
            var delta = differ.diff(items(source), items(target));

            assertReordersOnly(delta);
            // A small number of moves can express these block exchanges.
            assertTrue(delta.edits().size() <= 2, () -> "Expected at most two reorder edits, got " + delta.edits());
        }

        @Test
        void representsAComplexReorderingWithoutReplacingUnchangedElements() {
            assertReordersOnly(differ.diff(items(REORDER_BEFORE), items(REORDER_AFTER)));
        }

        @Test
        void distinguishesReorderingFromOtherEditsInAMixedChange() {
            var delta = differ.diff(items(MIXED_BEFORE), items(MIXED_AFTER));

            assertTrue(delta.edits().stream().anyMatch(SequenceDifferTest::isReordering));
            assertEquals(new EditFootprint(1, 1, 1), editFootprint(delta));
        }

        @ParameterizedTest
        @CsvSource({"'A X:1 B C','A B C Y:1'", "'P X1:1 A B C X2:1 S','P Y1:1 Y2:1 A B C S'"})
        void doesNotInferAReorderFromEqualValuesWithDifferentIdentities(String source, String target) {
            var delta = differ.diff(items(source), items(target));

            assertFalse(delta.edits().stream().anyMatch(SequenceDifferTest::isReordering));
        }

        @ParameterizedTest
        @CsvSource({"'L A M B R','L:1 A M B X'", "'L A D1:1 D2:1 B R','L:1 A D1:1 D2:1 B X'"})
        void keepsUnchangedOccurrencesBetweenMatchingNeighbors(String source, String target) {
            var delta = differ.diff(items(source), items(target));

            assertEquals(new EditFootprint(1, 1, 1), editFootprint(delta));
        }

        @ParameterizedTest
        @CsvSource({"'A B C D E F','C D E F A B'", "'P D1:1 A M B D2:1 S','P D2:1 B M A D1:1 S'"})
        void producesDeterministicEditsForEquivalentInputs(String source, String target) {
            var expected = differ.diff(items(source), items(target)).edits();
            for (int repeat = 0; repeat < 5; repeat++) {
                assertEquals(expected, differ.diff(items(source), items(target)).edits());
            }
        }
    }

    private void assertReplay(List<Occurrence> before, List<Occurrence> after, String scenario) {
        var delta = assertDoesNotThrow(() -> differ.diff(before, after), () -> scenario + " could not generate a delta");
        var replayed = assertDoesNotThrow(() -> delta.apply(before), () -> scenario + " could not apply " + delta.edits());
        assertStream(after, replayed, scenario);
    }

    private static void assertStream(List<Occurrence> expected, List<Occurrence> actual, String scenario) {
        assertEquals(expected.size(), actual.size(), () -> scenario + " stream length");
        for (int index = 0; index < expected.size(); index++) {
            Occurrence wanted = expected.get(index);
            Occurrence replayed = actual.get(index);
            int position = index;
            assertEquals(wanted.identity(), replayed.identity(), () -> scenario + " identity at index " + position);
            assertEquals(wanted.value(), replayed.value(), () -> scenario + " recorded value at index " + position);
        }
    }

    private static boolean isReordering(Edit<?> edit) {
        return edit instanceof Move<?>;
    }

    private static void assertReordersOnly(Delta<Occurrence> delta) {
        assertFalse(delta.isEmpty(), "Expected edits for a reordered stream");
        assertTrue(delta.edits().stream().allMatch(SequenceDifferTest::isReordering), () -> "Expected only reorder edits, got " + delta.edits());
    }

    private static int movedElements(Delta<Occurrence> delta) {
        return delta.edits().stream().mapToInt(edit -> edit instanceof Move<?> move ? move.range().length() : 0).sum();
    }

    // Brute force: the largest subset of the source that already has its target order.
    private static int longestKeptOrder(List<Occurrence> before, List<Occurrence> after) {
        int longest = 0;
        for (int subset = 0; subset < 1 << before.size(); subset++) {
            int bits = subset;
            var kept = IntStream.range(0, before.size()).filter(index -> (bits >> index & 1) != 0).map(index -> after.indexOf(before.get(index)))
                    .toArray();
            if (IntStream.range(1, kept.length).allMatch(index -> kept[index - 1] < kept[index])) {
                longest = Math.max(longest, kept.length);
            }
        }
        return longest;
    }

    private static EditFootprint editFootprint(Delta<Occurrence> delta) {
        int removed = 0;
        int inserted = 0;
        int retyped = 0;
        for (var edit : delta.edits()) {
            if (edit instanceof Delete<?> deletion) {
                removed += deletion.range().length();
            } else if (edit instanceof Insert<?> insertion) {
                inserted += insertion.elements().size();
            } else if (edit instanceof Update<?>) {
                retyped++;
            }
        }
        return new EditFootprint(removed, inserted, retyped);
    }

    private static List<Occurrence> items(String sequence) {
        if (sequence.isEmpty()) {
            return List.of();
        }
        return Arrays.stream(sequence.split(" ")).map(item -> {
            String[] parts = item.split(":");
            int value = parts.length == 1 ? 0 : Integer.parseInt(parts[1]);
            return new Occurrence(parts[0], value);
        }).toList();
    }

    private record Occurrence(String identity, int value) {
    }

    private record EditFootprint(int removed, int inserted, int retyped) {
    }
}
