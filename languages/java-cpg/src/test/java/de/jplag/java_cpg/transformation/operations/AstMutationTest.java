package de.jplag.java_cpg.transformation.operations;

import static de.jplag.java_cpg.transformation.matching.edges.Edges.BLOCK__STATEMENTS;
import static de.jplag.java_cpg.transformation.matching.edges.Edges.IF_STATEMENT__ELSE_STATEMENT;
import static de.jplag.java_cpg.transformation.matching.edges.Edges.IF_STATEMENT__THEN_STATEMENT;
import static de.jplag.java_cpg.transformation.matching.edges.Edges.THROW__EXCEPTION;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.fraunhofer.aisec.cpg.TranslationContext;
import de.fraunhofer.aisec.cpg.graph.Node;
import de.fraunhofer.aisec.cpg.graph.expressions.Block;
import de.fraunhofer.aisec.cpg.graph.expressions.Expression;
import de.fraunhofer.aisec.cpg.graph.expressions.IfElse;
import de.fraunhofer.aisec.cpg.graph.expressions.Reference;
import de.fraunhofer.aisec.cpg.graph.expressions.Return;
import de.fraunhofer.aisec.cpg.graph.expressions.Throw;
import de.jplag.java_cpg.transformation.matching.edges.CpgNthEdge;
import de.jplag.java_cpg.transformation.matching.pattern.Match;
import de.jplag.java_cpg.transformation.matching.pattern.NodePattern;
import de.jplag.java_cpg.transformation.matching.pattern.PatternRegistry;
import de.jplag.java_cpg.transformation.matching.pattern.SimpleGraphPattern;

class AstMutationTest {
    private final TranslationContext translationContext = new TranslationContext();

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2})
    void insertionPlacesAndParentsTheStatementAtTheRequestedSlot(int index) {
        var block = blockWithStatements(new Return(), new Return());
        var inserted = new Return();
        var expected = new ArrayList<>(block.getStatements());
        expected.add(index, inserted);
        var blockPattern = NodePattern.forNodeType(Block.class);
        var insertedPattern = NodePattern.forNodeType(Expression.class);
        var match = matchFor(blockPattern, block);
        match.register(insertedPattern, inserted);
        var slot = new CpgNthEdge<>(BLOCK__STATEMENTS, index);

        try (var mutationContext = new GraphMutationContext()) {
            new InsertOperation<>(blockPattern, slot, insertedPattern, false).resolveAndApply(match, translationContext, mutationContext);
        }

        assertStatements(block, expected);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2})
    void removalDetachesOnlyTheStatementAtTheRequestedSlot(int index) {
        var block = blockWithStatements(new Return(), new Return(), new Return());
        var expected = new ArrayList<>(block.getStatements());
        var removed = expected.remove(index);
        var slot = new CpgNthEdge<>(BLOCK__STATEMENTS, index);

        try (var mutationContext = new GraphMutationContext()) {
            RemoveOperation.apply(block, removed, slot, false, mutationContext);
        }

        assertStatements(block, expected);
        assertNull(removed.getAstParent());
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2})
    void replacementChangesOnlyTheRequestedSlotAndDetachesTheOriginal(int index) {
        var block = blockWithStatements(new Return(), new Return(), new Return());
        var replacement = new Return();
        var expected = new ArrayList<>(block.getStatements());
        var original = expected.set(index, replacement);
        var blockPattern = NodePattern.forNodeType(Block.class);
        var replacementPattern = NodePattern.forNodeType(Expression.class);
        var match = matchFor(blockPattern, block);
        match.register(replacementPattern, replacement);
        var slot = new CpgNthEdge<>(BLOCK__STATEMENTS, index);

        try (var mutationContext = new GraphMutationContext()) {
            new ReplaceOperation<>(blockPattern, slot, replacementPattern, false).resolveAndApply(match, translationContext, mutationContext);
        }

        assertStatements(block, expected);
        assertNull(original.getAstParent());
    }

    @Test
    void swappingBranchesKeepsBothBranchesParentedToTheSameIf() {
        var conditional = new IfElse();
        conditional.setScope(translationContext.getScopeManager().getGlobalScope());
        var originalThen = new Block();
        var originalElse = new Block();
        conditional.setThenStatement(originalThen);
        conditional.setElseStatement(originalElse);
        var ifPattern = NodePattern.forNodeType(IfElse.class);
        var thenPattern = NodePattern.forNodeType(Expression.class);
        var elsePattern = NodePattern.forNodeType(Expression.class);
        var match = matchFor(ifPattern, conditional);
        match.register(thenPattern, originalThen);
        match.register(elsePattern, originalElse);

        try (var mutationContext = new GraphMutationContext()) {
            new ReplaceOperation<>(ifPattern, IF_STATEMENT__THEN_STATEMENT, elsePattern, false).resolveAndApply(match, translationContext,
                    mutationContext);
            new ReplaceOperation<>(ifPattern, IF_STATEMENT__ELSE_STATEMENT, thenPattern, false).resolveAndApply(match, translationContext,
                    mutationContext);
        }

        assertSame(originalElse, conditional.getThenStatement());
        assertSame(originalThen, conditional.getElseStatement());
        assertSame(conditional, originalElse.getAstParent());
        assertSame(conditional, originalThen.getAstParent());
    }

    @Test
    void removingTheOldSlotDoesNotClearTheNewOwnersBacklink() {
        var moved = new Return();
        var oldOwner = blockWithStatements(moved);
        var newOwner = blockWithStatements(moved);

        try (var mutationContext = new GraphMutationContext()) {
            RemoveOperation.apply(oldOwner, moved, new CpgNthEdge<>(BLOCK__STATEMENTS, 0), false, mutationContext);
        }

        assertStatements(oldOwner, List.of());
        assertStatements(newOwner, List.of(moved));
    }

    @Test
    void replacingAThrownValueKeepsTheExceptionSlotAndParentOwnership() {
        var thrown = new Throw();
        thrown.setScope(translationContext.getScopeManager().getGlobalScope());
        var original = new Reference();
        thrown.setException(original);
        thrown.getExceptionEdge().getElement().setName("exception");
        var replacement = new Reference();
        var throwPattern = NodePattern.forNodeType(Throw.class);
        var replacementPattern = NodePattern.forNodeType(Expression.class);
        var match = matchFor(throwPattern, thrown);
        match.register(replacementPattern, replacement);

        try (var mutationContext = new GraphMutationContext()) {
            new ReplaceOperation<>(throwPattern, THROW__EXCEPTION, replacementPattern, false).resolveAndApply(match, translationContext,
                    mutationContext);
        }

        assertSame(replacement, thrown.getException());
        assertSame(thrown, replacement.getAstParent());
        assertNull(original.getAstParent());
        assertEquals("exception", thrown.getExceptionEdge().getElement().getName());
    }

    private Block blockWithStatements(Expression... statements) {
        var block = new Block();
        block.setScope(translationContext.getScopeManager().getGlobalScope());
        block.setStatements(List.of(statements));
        return block;
    }

    private static <T extends Node> Match matchFor(NodePattern<T> parentPattern, T parent) {
        var match = new Match(new SimpleGraphPattern<>(parentPattern, new PatternRegistry()));
        match.register(parentPattern, parent);
        return match;
    }

    private static void assertStatements(Block block, List<? extends Expression> expected) {
        var actual = block.getStatements();
        assertEquals(expected.size(), actual.size());
        for (int index = 0; index < expected.size(); index++) {
            var statement = actual.get(index);
            assertSame(expected.get(index), statement, "Statement at slot " + index);
            assertSame(block, statement.getAstParent(), "Parent of statement at slot " + index);
        }
    }
}
