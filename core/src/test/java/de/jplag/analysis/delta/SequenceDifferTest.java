package de.jplag.analysis.delta;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import de.jplag.analysis.delta.operators.Edit;
import de.jplag.analysis.delta.operators.Move;
import de.jplag.analysis.delta.operators.Replace;
import de.jplag.analysis.delta.operators.Swap;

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
        @CsvSource({"'',''", "'A ? D D','A ? D D'", "'','A B'", "'A B',''", "'B C','A B C'", "'A C','A B C'", "'A B','A B C'", "'A B C','B C'",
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
        @CsvSource({"'A:1 B:1','X:1 Y:1'", "'A B C','A B:1 C'", "'A B C D E','D:1 E A B C'", "'A ?:1 B C','A B ?:2 C'",
                "'P D:1 A B C D:2 S','P D:1 D:2 A B C S'", "'P D:1 A B C S','P D:2 A D:1 B C S'", "'L A ? B R','L:1 A ? B X'",
                "'L A D:1 D:2 B R','L:1 A D:1 D:2 B X'"})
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

        @ParameterizedTest(name = "seed {0}, ambiguous keys enabled: {1}")
        @CsvSource({"9013,false", "14791,true"})
        void reconstructsRandomizedStreams(long seed, boolean ambiguousKeys) {
            Random random = new Random(seed);
            for (int trial = 0; trial < 750; trial++) {
                List<Occurrence> before = IntStream.range(0, random.nextInt(50))
                        .mapToObj(index -> randomOccurrence(random, "original." + index, ambiguousKeys)).toList();
                List<Occurrence> after = new ArrayList<>(before);

                for (int operation = 0; operation < 15; operation++) {
                    switch (random.nextInt(4)) {
                        case 0 -> after.add(random.nextInt(after.size() + 1), randomOccurrence(random, "inserted." + operation, ambiguousKeys));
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
            assertTrue(differ.diff(items("A ? D:1 D:2"), items("A ? D:1 D:2")).isEmpty());
        }

        @ParameterizedTest
        @CsvSource({"'A C','A B C',0,1", "'A B C','A C',1,0", "'A B C','A X C',1,1", "'A B C','A B:1 C',1,1"})
        void confinesLocalEditsToChangedElements(String source, String target, int removed, int inserted) {
            var delta = differ.diff(items(source), items(target));

            assertFalse(delta.edits().stream().anyMatch(SequenceDifferTest::isReordering));
            assertEquals(new ReplacementFootprint(removed, inserted), replacementFootprint(delta));
        }

        @Test
        void preservesLargeUnchangedRangesBetweenDisconnectedEdits() {
            List<Occurrence> before = IntStream.range(0, 4000).mapToObj(index -> new Occurrence(Optional.of(Integer.toString(index)), 0)).toList();
            List<Occurrence> after = new ArrayList<>(before);
            after.set(725, new Occurrence(before.get(725).identity(), 1));
            after.remove(950);
            after.add(3100, new Occurrence(Optional.of("new"), 0));

            var delta = differ.diff(before, List.copyOf(after));

            assertFalse(delta.edits().stream().anyMatch(SequenceDifferTest::isReordering));
            assertEquals(new ReplacementFootprint(2, 2), replacementFootprint(delta));
        }

        @ParameterizedTest
        @CsvSource({"'L A B X Y C D E R','L A B C D E X Y R'", "'L A B C D R','L C D A B R'", "'L A B C D E R','L D E A B C R'",
                "'L A B M N C D R','L C D M N A B R'", "'L A B M N C D E R','L C D E M N A B R'"})
        void representsSimpleBlockReordersWithoutReplacementsOrExtraMoves(String source, String target) {
            var delta = differ.diff(items(source), items(target));

            assertReordersOnly(delta);
            // A swap or a small number of moves can express these block exchanges.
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
            assertEquals(new ReplacementFootprint(2, 2), replacementFootprint(delta));
        }

        @ParameterizedTest
        @CsvSource({"'A ? B C','A B C ?'", "'P D A B C D S','P D D A B C S'"})
        void doesNotInferAReorderFromAmbiguousOccurrencesAlone(String source, String target) {
            var delta = differ.diff(items(source), items(target));

            assertFalse(delta.edits().stream().anyMatch(SequenceDifferTest::isReordering));
        }

        @ParameterizedTest
        @CsvSource({"'A B C D E F','C D E F A B'", "'P D:1 A ? B D:2 S','P D:2 B ? A D:1 S'"})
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
        return edit instanceof Move<?> || edit instanceof Swap<?>;
    }

    private static void assertReordersOnly(Delta<Occurrence> delta) {
        assertFalse(delta.isEmpty(), "Expected edits for a reordered stream");
        assertTrue(delta.edits().stream().allMatch(SequenceDifferTest::isReordering), () -> "Expected only reorder edits, got " + delta.edits());
    }

    private static ReplacementFootprint replacementFootprint(Delta<Occurrence> delta) {
        int removed = 0;
        int inserted = 0;
        for (var edit : delta.edits()) {
            if (edit instanceof Replace<?> replacement) {
                removed += replacement.range().length();
                inserted += replacement.replacement().size();
            }
        }
        return new ReplacementFootprint(removed, inserted);
    }

    private static List<Occurrence> items(String sequence) {
        if (sequence.isEmpty()) {
            return List.of();
        }
        return Arrays.stream(sequence.split(" ")).map(item -> {
            String[] parts = item.split(":");
            Optional<String> identity = parts[0].equals("?") ? Optional.empty() : Optional.of(parts[0]);
            int value = parts.length == 1 ? 0 : Integer.parseInt(parts[1]);
            return new Occurrence(identity, value);
        }).toList();
    }

    private static Occurrence randomOccurrence(Random random, String uniqueKey, boolean ambiguousKeys) {
        Optional<String> identity = Optional.of(uniqueKey);
        if (ambiguousKeys) {
            identity = switch (random.nextInt(5)) {
                case 0 -> Optional.empty();
                case 1 -> Optional.of("duplicate." + random.nextInt(3));
                default -> identity;
            };
        }
        return new Occurrence(identity, random.nextInt(5));
    }

    private record Occurrence(Optional<String> identity, int value) {
    }

    private record ReplacementFootprint(int removed, int inserted) {
    }
}
