package de.jplag.java_cpg.transformation.operations;

import static de.jplag.java_cpg.transformation.matching.edges.Edges.BLOCK__STATEMENTS;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.fraunhofer.aisec.cpg.ScopeManager;
import de.fraunhofer.aisec.cpg.TranslationContext;
import de.fraunhofer.aisec.cpg.graph.Name;
import de.fraunhofer.aisec.cpg.graph.Node;
import de.fraunhofer.aisec.cpg.graph.edges.flows.EvaluationOrder;
import de.fraunhofer.aisec.cpg.graph.expressions.BinaryOperator;
import de.fraunhofer.aisec.cpg.graph.expressions.Block;
import de.fraunhofer.aisec.cpg.graph.expressions.Expression;
import de.fraunhofer.aisec.cpg.graph.expressions.IfElse;
import de.fraunhofer.aisec.cpg.graph.expressions.Reference;
import de.fraunhofer.aisec.cpg.graph.expressions.Return;
import de.fraunhofer.aisec.cpg.graph.scopes.GlobalScope;
import de.fraunhofer.aisec.cpg.sarif.PhysicalLocation;
import de.fraunhofer.aisec.cpg.sarif.Region;
import de.jplag.java_cpg.transformation.TransformationException;
import de.jplag.java_cpg.transformation.matching.edges.CpgNthEdge;

class TransformationUtilTest {
    @Test
    void replacementPreservesFanOutAndUnrelatedJoinPredecessors() {
        var before = node("before");
        var original = node("original");
        var replacement = node("replacement");
        var taken = node("taken");
        var skipped = node("skipped");
        var unrelated = node("unrelated");
        connect(before, original, true);
        connect(original, taken, true);
        connect(original, skipped, false);
        var joinEdge = connect(unrelated, skipped);

        try (var context = new GraphMutationContext()) {
            TransformationUtil.transferEogPredecessor(original, replacement, context);
            TransformationUtil.transferEogSuccessor(original, replacement, context);
        }

        assertEquals(1, before.getNextEOGEdges().size());
        assertEdge(before, replacement, true);
        assertEquals(2, replacement.getNextEOGEdges().size());
        assertEdge(replacement, taken, true);
        assertEdge(replacement, skipped, false);
        assertEquals(2, skipped.getPrevEOGEdges().size());
        assertSame(joinEdge, assertEdge(unrelated, skipped, null));
        assertDetached(original);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void replacementPreservesAllIncomingEdges(boolean sharedPredecessor) {
        var first = node("first");
        var second = sharedPredecessor ? first : node("second");
        var original = node("original");
        var replacement = node("replacement");
        var previous = node("previous");
        var unrelated = node("unrelated");
        var taken = connect(first, original, true, true);
        connect(second, original, false);
        connect(previous, replacement);
        var unchanged = connect(first, unrelated);

        try (var context = new GraphMutationContext()) {
            TransformationUtil.transferEogPredecessor(original, replacement, context);
        }

        assertSame(taken, assertEdge(first, replacement, true));
        assertEdge(second, replacement, false);
        assertEquals(Boolean.TRUE, taken.getUnreachable());
        assertEquals(2, replacement.getPrevEOGEdges().size());
        assertSame(unchanged, assertEdge(first, unrelated, null));
        assertTrue(original.getPrevEOGEdges().isEmpty());
        assertTrue(previous.getNextEOGEdges().isEmpty());
    }

    @Test
    void promotingAnExistingEntryPreservesIncomingEdgeIdentity() {
        var first = node("first");
        var second = node("second");
        var replacement = node("replacement");
        var original = new Block();
        original.setStatements(List.of(replacement));
        var taken = connect(first, replacement, true, true);
        var skipped = connect(second, replacement, false);

        assertSame(replacement, TransformationUtil.getEntry(original));
        try (var context = new GraphMutationContext()) {
            TransformationUtil.transferEogPredecessor(original, replacement, context);
        }

        assertEquals(2, replacement.getPrevEOGEdges().size());
        assertSame(taken, assertEdge(first, replacement, true));
        assertSame(skipped, assertEdge(second, replacement, false));
        assertEquals(1, first.getNextEOGEdges().size());
        assertEquals(1, second.getNextEOGEdges().size());
        assertEquals(Boolean.TRUE, taken.getUnreachable());
    }

    @Test
    void replacingAMovedNodeUsesItsCurrentIncomingEdge() {
        var before = node("before");
        var moved = node("moved");
        var after = node("after");
        var destinationPredecessor = node("destinationPredecessor");
        var destination = node("destination");
        var replacement = node("replacement");
        var historical = connect(before, moved, false);
        connect(moved, after);
        connect(destinationPredecessor, destination, true);
        EvaluationOrder current;

        try (var context = new GraphMutationContext()) {
            TransformationUtil.insertBefore(moved, destination, context);
            current = assertEdge(destinationPredecessor, moved, true);
            assertSame(context.getDummyNeighbor(), historical.getEnd());

            TransformationUtil.transferEogPredecessor(moved, replacement, context);

            assertSame(context.getDummyNeighbor(), historical.getEnd());
            assertSame(replacement, current.getEnd());
        }

        assertSame(current, assertEdge(destinationPredecessor, replacement, true));
        assertEquals(1, destinationPredecessor.getNextEOGEdges().size());
        assertEquals(1, replacement.getPrevEOGEdges().size());
        assertTrue(before.getNextEOGEdges().isEmpty());
        assertTrue(moved.getPrevEOGEdges().isEmpty());
        assertTrue(after.getPrevEOGEdges().isEmpty());
        assertEdge(moved, destination, null);
    }

    @Test
    void replacementDoesNotConsumeAnUnrelatedCutFromTheSamePredecessor() {
        var before = node("before");
        var pending = node("pending");
        var original = node("original");
        var replacement = node("replacement");
        var pendingOutgoing = connect(before, pending, false);
        var transferred = connect(before, original, true);

        try (var context = new GraphMutationContext()) {
            TransformationUtil.disconnectPredecessors(pending, TransformationUtil.getEntry(pending), context);
            var pendingIncoming = pending.getPrevEOGEdges().getFirst();

            TransformationUtil.transferEogPredecessor(original, replacement, context);

            assertSame(context.getDummyNeighbor(), pendingOutgoing.getEnd());
            assertSame(pendingIncoming, pending.getPrevEOGEdges().getFirst());
            assertTrue(context.getDummyNeighbor().getPrevEOGEdges().stream().anyMatch(edge -> edge == pendingOutgoing));
            assertTrue(context.getDummyNeighbor().getNextEOGEdges().stream().anyMatch(edge -> edge == pendingIncoming));
            assertSame(transferred, assertEdge(before, replacement, true));
            assertEquals(1, replacement.getPrevEOGEdges().size());
        }

        assertSame(transferred, assertEdge(before, replacement, true));
        assertEquals(1, before.getNextEOGEdges().size());
        assertEquals(1, replacement.getPrevEOGEdges().size());
        assertTrue(pending.getPrevEOGEdges().isEmpty());
        assertTrue(original.getPrevEOGEdges().isEmpty());
    }

    @Test
    void consecutiveReplacementsUseCurrentEdges() {
        var before = node("before");
        var original = node("original");
        var first = node("first");
        var second = node("second");
        var after = node("after");
        var incoming = connect(before, original, true);
        connect(original, after);

        try (var context = new GraphMutationContext()) {
            TransformationUtil.transferEogPredecessor(original, first, context);
            TransformationUtil.transferEogSuccessor(original, first, context);
            TransformationUtil.transferEogPredecessor(first, second, context);
            TransformationUtil.transferEogSuccessor(first, second, context);
        }

        assertSame(incoming, assertEdge(before, second, true));
        assertEdge(second, after, null);
        assertDetached(original, first);
    }

    @Test
    void removalPreservesEveryPredecessorAndSuccessor() {
        var first = node("first");
        var second = node("second");
        var removed = node("removed");
        var taken = node("taken");
        var skipped = node("skipped");
        connect(first, removed, true);
        connect(second, removed);
        connect(removed, taken, true);
        connect(removed, skipped, false);
        var block = new Block();
        block.setStatements(List.of(removed));

        try (var context = new GraphMutationContext()) {
            RemoveOperation.apply(block, removed, new CpgNthEdge<>(BLOCK__STATEMENTS, 0), true, context);
        }

        assertTrue(block.getStatements().isEmpty());
        for (Node predecessor : List.of(first, second)) {
            assertEquals(2, predecessor.getNextEOGEdges().size());
            Boolean branch = predecessor == first ? true : null;
            assertEdge(predecessor, taken, branch);
            assertEdge(predecessor, skipped, branch);
        }
        assertEquals(2, taken.getPrevEOGEdges().size());
        assertEquals(2, skipped.getPrevEOGEdges().size());
        assertDetached(removed);
    }

    @Test
    void consecutiveRemovalsUseCurrentPredecessors() {
        var before = node("before");
        var first = node("first");
        var second = node("second");
        var after = node("after");
        connect(before, first, true);
        connect(first, second);
        connect(second, after);

        try (var context = new GraphMutationContext()) {
            TransformationUtil.removeFromEog(first, context);
            TransformationUtil.removeFromEog(second, context);
        }

        assertEquals(1, before.getNextEOGEdges().size());
        assertEdge(before, after, true);
        assertDetached(first, second);
        assertEquals(1, after.getPrevEOGEdges().size());
    }

    @Test
    void removalKeepsTheSurvivingDecisionLabel() {
        var before = node("before");
        var removed = node("removed");
        var after = node("after");
        connect(before, removed, true);
        connect(removed, after, false);

        try (var context = new GraphMutationContext()) {
            TransformationUtil.removeFromEog(removed, context);
        }

        assertEquals(1, before.getNextEOGEdges().size());
        assertEdge(before, after, true);
        assertDetached(removed);
    }

    @ParameterizedTest
    @CsvSource({"true, false, true", "false, true, true", "true, true, true", "false, false, false", ", true, true", "true, , true", ", , false"})
    void removalComposesReachability(Boolean incoming, Boolean outgoing, Boolean expected) {
        var before = node("before");
        var removed = node("removed");
        var after = node("after");
        connect(before, removed, null, Boolean.TRUE.equals(incoming));
        connect(removed, after, null, Boolean.TRUE.equals(outgoing));

        try (var context = new GraphMutationContext()) {
            TransformationUtil.removeFromEog(removed, context);
        }

        assertEquals(1, before.getNextEOGEdges().size());
        var edge = assertEdge(before, after, null);
        assertEquals(expected, edge.getUnreachable());
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2})
    void insertionSplicesTheSequenceAtEveryPosition(int index) {
        var before = node("before");
        var first = node("first");
        var second = node("second");
        var after = node("after");
        var inserted = node("inserted");
        connect(before, first, true);
        connect(first, second);
        connect(second, after);
        var block = new Block();
        block.setStatements(List.of(first, second));
        var translationContext = translationContext(block);
        var operation = new InsertOperation<Block, Expression>(null, new CpgNthEdge<>(BLOCK__STATEMENTS, index), null, true);

        try (var context = new GraphMutationContext()) {
            operation.apply(translationContext, block, inserted, index, context);
        }

        var expected = new ArrayList<Node>(List.of(before, first, second, after));
        expected.add(index + 1, inserted);
        for (int position = 0; position < expected.size() - 1; position++) {
            Node start = expected.get(position);
            Node end = expected.get(position + 1);
            assertEquals(1, start.getNextEOGEdges().size());
            assertEdge(start, end, position == 0 ? true : null);
        }
        assertEquals(expected.subList(1, expected.size() - 1), block.getStatements());
        assertTrue(before.getPrevEOGEdges().isEmpty());
        assertTrue(after.getNextEOGEdges().isEmpty());
    }

    @Test
    void insertionRejectsDistinctContinuationsBeforeChangingTheGraph() {
        var before = node("before");
        var inserted = node("inserted");
        var taken = node("taken");
        var skipped = node("skipped");
        connect(before, taken, true);
        connect(before, skipped, false);
        var block = new Block();
        block.setStatements(List.of(before));
        var translationContext = translationContext(block);
        var operation = new InsertOperation<Block, Expression>(null, new CpgNthEdge<>(BLOCK__STATEMENTS, 1), null, true);

        try (var context = new GraphMutationContext()) {
            assertThrows(TransformationException.class, () -> operation.apply(translationContext, block, inserted, 1, context));
        }

        assertEquals(List.of(before), block.getStatements());
        assertEquals(2, before.getNextEOGEdges().size());
        assertEdge(before, taken, true);
        assertEdge(before, skipped, false);
        assertDetached(inserted);
    }

    @Test
    void insertionReconnectsEverySubtreeExit() {
        var predecessor = branchingNode("predecessor");
        var first = predecessor.getThenStatement();
        var second = predecessor.getElseStatement();
        var continuation = node("continuation");
        connect(first, continuation);
        connect(second, continuation);
        var inserted = branchingNode("inserted");
        var entry = inserted.getCondition();
        var insertedFirst = inserted.getThenStatement();
        var insertedSecond = inserted.getElseStatement();
        var oldPredecessor = node("oldPredecessor");
        var oldSuccessor = node("oldSuccessor");
        connect(oldPredecessor, entry);
        connect(insertedFirst, oldSuccessor);
        connect(insertedSecond, oldSuccessor);

        try (var context = new GraphMutationContext()) {
            TransformationUtil.insertAfter(inserted, predecessor, context);
        }

        for (Node exit : List.of(first, second)) {
            assertEquals(1, exit.getNextEOGEdges().size());
            assertEdge(exit, entry, null);
        }
        for (Node exit : List.of(insertedFirst, insertedSecond)) {
            assertEquals(1, exit.getNextEOGEdges().size());
            assertEdge(exit, continuation, null);
        }
        assertTrue(oldPredecessor.getNextEOGEdges().isEmpty());
        assertTrue(oldSuccessor.getPrevEOGEdges().isEmpty());
    }

    @Test
    void replacementRejectsAmbiguousExitMappingBeforeDisconnecting() {
        var original = branchingNode("original");
        var replacement = branchingNode("replacement");
        var taken = node("taken");
        var skipped = node("skipped");
        var discarded = node("discarded");
        var originalFirst = original.getThenStatement();
        var originalSecond = original.getElseStatement();
        connect(originalFirst, taken);
        connect(originalSecond, skipped);
        var replacementFirst = replacement.getThenStatement();
        var replacementSecond = replacement.getElseStatement();
        connect(replacementFirst, discarded);
        connect(replacementSecond, discarded);

        try (var context = new GraphMutationContext()) {
            assertThrows(TransformationException.class, () -> TransformationUtil.transferEogSuccessor(original, replacement, context));
        }

        assertEdge(originalFirst, taken, null);
        assertEdge(originalSecond, skipped, null);
        assertEdge(replacementFirst, discarded, null);
        assertEdge(replacementSecond, discarded, null);
    }

    @Test
    void consumingACutDoesNotConsumeAnEarlierCutWithTheSameEndpoints() {
        var before = node("before");
        var removed = node("removed");
        var after = node("after");
        connect(before, removed);

        try (var context = new GraphMutationContext()) {
            TransformationUtil.disconnectPredecessors(removed, TransformationUtil.getEntry(removed), context);
            var pendingOutgoing = before.getNextEOGEdges().getFirst();
            var pendingIncoming = removed.getPrevEOGEdges().getFirst();
            connect(before, removed, true);
            connect(removed, after);

            TransformationUtil.removeFromEog(removed, context);

            assertTrue(before.getNextEOGEdges().stream().anyMatch(edge -> edge == pendingOutgoing));
            assertTrue(removed.getPrevEOGEdges().stream().anyMatch(edge -> edge == pendingIncoming));
            assertEdge(before, after, true);
        }

        assertEquals(1, before.getNextEOGEdges().size());
        assertTrue(removed.getPrevEOGEdges().isEmpty());
    }

    @Test
    void insertingAnAlreadyAdjacentNodeDoesNotChangeTheSequence() {
        var before = node("before");
        var inserted = node("inserted");
        var after = node("after");
        var prefix = connect(before, inserted);
        var suffix = connect(inserted, after);

        try (var context = new GraphMutationContext()) {
            TransformationUtil.insertAfter(inserted, before, context);
        }

        assertSame(prefix, assertEdge(before, inserted, null));
        assertSame(suffix, assertEdge(inserted, after, null));
        assertEquals(1, inserted.getPrevEOGEdges().size());
        assertEquals(1, inserted.getNextEOGEdges().size());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void insertingAReturnDoesNotCreateFallThrough(boolean append) {
        var before = node("before");
        var after = node("after");
        var inserted = new Return();
        connect(before, after);

        try (var context = new GraphMutationContext()) {
            if (append) {
                TransformationUtil.insertAfter(inserted, before, context);
            } else {
                TransformationUtil.insertBefore(inserted, after, context);
            }
        }

        assertEdge(before, inserted, null);
        assertTrue(inserted.getNextEOGEdges().isEmpty());
        assertTrue(after.getPrevEOGEdges().isEmpty());
    }

    @Test
    void promotingExistingExitsPreservesTheirSeparateContinuations() {
        var replacement = branchingNode("replacement");
        var original = new Block();
        original.setStatements(List.of(replacement));
        var taken = node("taken");
        var skipped = node("skipped");
        connect(replacement.getThenStatement(), taken);
        connect(replacement.getElseStatement(), skipped);

        try (var context = new GraphMutationContext()) {
            TransformationUtil.transferEogSuccessor(original, replacement, context);
        }

        assertEquals(1, replacement.getThenStatement().getNextEOGEdges().size());
        assertEquals(1, replacement.getElseStatement().getNextEOGEdges().size());
        assertEdge(replacement.getThenStatement(), taken, null);
        assertEdge(replacement.getElseStatement(), skipped, null);
    }

    @Test
    void insertionPreservesAllIncomingBranches() {
        var first = node("first");
        var second = node("second");
        var inserted = node("inserted");
        var successor = node("successor");
        connect(first, successor, true);
        connect(second, successor, false);

        try (var context = new GraphMutationContext()) {
            TransformationUtil.insertBefore(inserted, successor, context);
        }

        assertEdge(first, inserted, true);
        assertEdge(second, inserted, false);
        assertEquals(2, inserted.getPrevEOGEdges().size());
        assertEquals(1, inserted.getNextEOGEdges().size());
        assertEdge(inserted, successor, null);
        assertEquals(1, successor.getPrevEOGEdges().size());
    }

    @Test
    void movingAStatementRetainsPlaceholdersForDfgReconnection() {
        var before = node("before");
        var moved = node("moved");
        var after = node("after");
        var destinationPredecessor = node("destinationPredecessor");
        var destination = node("destination");
        connect(before, moved);
        connect(moved, after);
        connect(destinationPredecessor, destination);

        try (var context = new GraphMutationContext()) {
            TransformationUtil.insertBefore(moved, destination, context);

            assertEdge(before, context.getDummyNeighbor(), null);
            assertEdge(context.getDummyNeighbor(), after, null);
            assertEdge(destinationPredecessor, moved, null);
            assertEdge(moved, destination, null);
            assertEquals(1, moved.getPrevEOGEdges().size());
            assertEquals(1, moved.getNextEOGEdges().size());
        }
    }

    @Test
    void retargetingPreservesParallelEdgesWhenTheInsertionIndexWouldCollide() {
        var before = node("before");
        var original = node("original");
        var target = node("target");
        connect(before, node("filler"));
        var retained = connect(before, target);
        var retargeted = connect(before, original);
        // After the retargeted edge is detached, the retained index matches the outgoing list size.
        before.getNextEOGEdges().remove(0);

        TransformationUtil.retargetEogEdge(retargeted, target);

        assertEquals(2, before.getNextEOGEdges().size());
        assertEquals(2, target.getPrevEOGEdges().size());
        assertSame(retained, before.getNextEOGEdges().getFirst());
        assertReciprocalEdge(before, target, retained);
        assertReciprocalEdge(before, target, retargeted);
        assertDetached(original);

        TransformationUtil.removeEogEdge(retargeted);

        assertEquals(1, before.getNextEOGEdges().size());
        assertSame(retained, assertEdge(before, target, null));
        assertEquals(1, target.getPrevEOGEdges().size());
    }

    @Test
    void replacingAMovedEntryKeepsRepeatedCutsReciprocalUntilClose() {
        var before = node("before");
        var moved = node("moved");
        var after = node("after");
        var destinationPredecessor = node("destinationPredecessor");
        var destination = node("destination");
        var replacement = node("replacement");
        connect(before, moved);
        connect(moved, after);
        connect(destinationPredecessor, destination);
        var context = new GraphMutationContext();
        var dummy = context.getDummyNeighbor();
        EvaluationOrder current;

        try (context) {
            TransformationUtil.disconnectPredecessors(moved, TransformationUtil.getEntry(moved), context);
            var firstCut = assertEdge(before, dummy, null);
            var detachedEntry = assertEdge(dummy, moved, null);
            assertReciprocalEdge(dummy, moved, detachedEntry);

            connect(before, moved);
            TransformationUtil.insertBefore(moved, destination, context);
            var secondCut = before.getNextEOGEdges().stream().filter(edge -> edge != firstCut).findFirst().orElseThrow();
            var detachedExit = assertEdge(dummy, after, null);
            current = assertEdge(destinationPredecessor, moved, null);

            TransformationUtil.transferEogPredecessor(moved, replacement, context);

            assertEquals(2, before.getNextEOGEdges().size());
            assertEquals(2, dummy.getPrevEOGEdges().size());
            assertReciprocalEdge(before, dummy, firstCut);
            assertReciprocalEdge(before, dummy, secondCut);
            assertEquals(1, dummy.getNextEOGEdges().size());
            assertEquals(1, after.getPrevEOGEdges().size());
            assertReciprocalEdge(dummy, after, detachedExit);
            assertEquals(1, destinationPredecessor.getNextEOGEdges().size());
            assertReciprocalEdge(destinationPredecessor, replacement, current);
            assertTrue(moved.getPrevEOGEdges().isEmpty());
        }

        assertDetached(before, dummy, after);
        assertSame(current, assertEdge(destinationPredecessor, replacement, null));
        assertEquals(1, replacement.getPrevEOGEdges().size());
    }

    @Test
    void detachingAnEdgeKeepsItsPositionAtBothRealEndpoints() {
        var predecessor = node("predecessor");
        var target = node("target");
        var firstBranch = connect(predecessor, node("firstBranch"));
        var internalPredecessor = node("internalPredecessor");
        var firstJoin = connect(internalPredecessor, target, true);
        var secondJoin = connect(internalPredecessor, target, false);
        var detached = connect(predecessor, target, true, true);
        var lastBranch = connect(predecessor, node("lastBranch"));
        var lastJoin = connect(internalPredecessor, target);
        var block = new Block();
        block.setStatements(List.of(internalPredecessor, target));

        try (var context = new GraphMutationContext()) {
            TransformationUtil.disconnectPredecessors(block, target, context);

            var dummy = context.getDummyNeighbor();
            var incoming = assertEdge(dummy, target, true);
            assertSame(firstBranch, predecessor.getNextEOGEdges().get(0));
            assertSame(detached, predecessor.getNextEOGEdges().get(1));
            assertSame(lastBranch, predecessor.getNextEOGEdges().get(2));
            assertSame(firstJoin, target.getPrevEOGEdges().get(0));
            assertSame(secondJoin, target.getPrevEOGEdges().get(1));
            assertSame(incoming, target.getPrevEOGEdges().get(2));
            assertSame(lastJoin, target.getPrevEOGEdges().get(3));
            assertTrue(incoming.getUnreachable());
            assertReciprocalEdge(predecessor, dummy, detached);
            assertReciprocalEdge(dummy, target, incoming);
        }
    }

    @Test
    void reconnectingOneDetachedExitLeavesItsParallelCutAvailable() {
        var oldExit = node("oldExit");
        var newExit = node("newExit");
        var successor = node("successor");
        var first = connect(oldExit, successor, true, true);
        var second = connect(oldExit, successor, true, true);
        EvaluationOrder adopted;

        try (var context = new GraphMutationContext()) {
            TransformationUtil.disconnectPredecessors(successor, successor, context);
            var dummy = context.getDummyNeighbor();
            var retained = context.getDetachedIncomingHalf(first);
            adopted = context.getDetachedIncomingHalf(second);

            TransformationUtil.retargetEogStart(adopted, newExit);

            assertEquals(2, successor.getPrevEOGEdges().size());
            assertSame(retained, successor.getPrevEOGEdges().getFirst());
            assertSame(adopted, successor.getPrevEOGEdges().getLast());
            assertReciprocalEdge(dummy, successor, retained);
            assertReciprocalEdge(newExit, successor, adopted);
            assertTrue(adopted.getUnreachable());
            assertEquals(Boolean.TRUE, adopted.getBranch());
        }

        assertDetached(oldExit);
        assertSame(adopted, successor.getPrevEOGEdges().getFirst());
        assertEquals(1, successor.getPrevEOGEdges().size());
        assertReciprocalEdge(newExit, successor, adopted);
    }

    @Test
    void astSuccessorRequiresAnEdgeFromTheActualExit() {
        var location = new PhysicalLocation(URI.create("file:///Example.java"), new Region(1, 1, 1, 2));
        var exit = node("value");
        var otherExit = node("value");
        exit.setLocation(location);
        otherExit.setLocation(location);
        assertEquals(exit, otherExit);
        assertNotSame(exit, otherExit);

        var destination = node("destination");
        connect(exit, node("different continuation"));
        connect(otherExit, destination);

        assertFalse(TransformationUtil.isAstSuccessor(exit, destination));
    }

    @Test
    void astSuccessorRecognizesAnExternalExitEqualToAnInternalNode() {
        var location = new PhysicalLocation(URI.create("file:///Example.java"), new Region(1, 1, 1, 2));
        var externalExit = node("value");
        var internalNode = node("value");
        externalExit.setLocation(location);
        internalNode.setLocation(location);
        assertEquals(externalExit, internalNode);
        assertNotSame(externalExit, internalNode);

        var destination = new Block();
        destination.setStatements(List.of(internalNode));
        var incoming = connect(externalExit, destination);

        assertSame(incoming, TransformationUtil.getEntryEdges(destination, destination).getFirst());
        assertTrue(TransformationUtil.isAstSuccessor(externalExit, destination));
    }

    @Test
    void exitEdgesRecognizeAnExternalTargetEqualToAnInternalNode() {
        var location = new PhysicalLocation(URI.create("file:///Example.java"), new Region(1, 1, 1, 2));
        var internalTarget = node("target");
        var externalTarget = node("target");
        internalTarget.setLocation(location);
        externalTarget.setLocation(location);
        assertEquals(internalTarget, externalTarget);
        assertNotSame(internalTarget, externalTarget);

        var exit = node("exit");
        var subtree = new Block();
        subtree.setStatements(List.of(exit, internalTarget));
        connect(exit, internalTarget, true);
        var outgoing = connect(exit, externalTarget, false);

        var exits = TransformationUtil.getExitEdges(subtree, List.of(exit));
        assertEquals(1, exits.size());
        assertSame(outgoing, exits.getFirst());
    }

    @Test
    void bordersRecognizeExternalNeighborsEqualToInternalNodes() {
        var location = new PhysicalLocation(URI.create("file:///Example.java"), new Region(1, 1, 1, 2));
        var entry = node("entry");
        var exit = node("exit");
        var predecessor = node("exit");
        var successor = node("entry");
        for (var candidate : List.of(entry, exit, predecessor, successor)) {
            candidate.setLocation(location);
        }
        assertEquals(exit, predecessor);
        assertNotSame(exit, predecessor);
        assertEquals(entry, successor);
        assertNotSame(entry, successor);

        var subtree = new BinaryOperator();
        subtree.setLhs(entry);
        subtree.setRhs(exit);
        connect(predecessor, entry);
        connect(entry, exit);
        connect(exit, successor);

        var borders = TransformationUtil.getEogBorders(subtree);
        assertEquals(1, borders.getEntries().size());
        assertSame(entry, borders.getEntries().getFirst());
        assertEquals(1, borders.getExits().size());
        assertSame(exit, borders.getExits().getFirst());
    }

    private static void assertReciprocalEdge(Node start, Node end, EvaluationOrder edge) {
        assertSame(start, edge.getStart());
        assertSame(end, edge.getEnd());
        assertEquals(1L, start.getNextEOGEdges().stream().filter(outgoing -> outgoing == edge).count());
        assertEquals(1L, end.getPrevEOGEdges().stream().filter(incoming -> incoming == edge).count());
    }

    private static IfElse branchingNode(String name) {
        var statement = new IfElse();
        var condition = node(name + "Condition");
        var first = node(name + "First");
        var second = node(name + "Second");
        statement.setCondition(condition);
        statement.setThenStatement(first);
        statement.setElseStatement(second);
        connect(condition, first, true);
        connect(condition, second, false);
        return statement;
    }

    private static TranslationContext translationContext(Block block) {
        var context = mock(TranslationContext.class);
        var scopeManager = mock(ScopeManager.class);
        var scope = new GlobalScope();
        when(context.getScopeManager()).thenReturn(scopeManager);
        when(scopeManager.lookupScope(block)).thenReturn(scope);
        return context;
    }

    private static Reference node(String name) {
        var reference = new Reference();
        reference.setName(new Name(name, null, "."));
        return reference;
    }

    private static EvaluationOrder connect(Node start, Node end) {
        return connect(start, end, null);
    }

    private static EvaluationOrder connect(Node start, Node end, Boolean branch) {
        return connect(start, end, branch, false);
    }

    private static EvaluationOrder connect(Node start, Node end, Boolean branch, boolean unreachable) {
        var edge = new EvaluationOrder(start, end, unreachable, branch);
        start.getNextEOGEdges().add(edge);
        return edge;
    }

    private static void assertDetached(Node... nodes) {
        for (Node node : nodes) {
            assertTrue(node.getPrevEOGEdges().isEmpty(), () -> "Unexpected incoming EOG edges at " + node.getName());
            assertTrue(node.getNextEOGEdges().isEmpty(), () -> "Unexpected outgoing EOG edges at " + node.getName());
        }
    }

    private static EvaluationOrder assertEdge(Node start, Node end, Boolean branch) {
        String description = start.getName() + " -> " + end.getName() + " (branch=" + branch + ")";
        var edges = start.getNextEOGEdges().stream().filter(edge -> edge.getEnd() == end && Objects.equals(branch, edge.getBranch())).toList();
        assertEquals(1, edges.size(), "Expected exactly one EOG edge: " + description);
        var edge = edges.getFirst();
        assertSame(start, edge.getStart(), "Incorrect EOG edge source: " + description);
        assertTrue(end.getPrevEOGEdges().stream().anyMatch(incoming -> incoming == edge), "Missing reciprocal EOG edge: " + description);
        return edge;
    }
}
