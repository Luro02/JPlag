package de.jplag.java_cpg.transformation.operations;

import java.util.List;

import de.fraunhofer.aisec.cpg.TranslationContext;
import de.fraunhofer.aisec.cpg.graph.Node;
import de.fraunhofer.aisec.cpg.graph.declarations.Function;
import de.fraunhofer.aisec.cpg.graph.declarations.Namespace;
import de.fraunhofer.aisec.cpg.graph.declarations.Record;
import de.fraunhofer.aisec.cpg.graph.declarations.Template;
import de.fraunhofer.aisec.cpg.graph.expressions.Assert;
import de.fraunhofer.aisec.cpg.graph.expressions.Block;
import de.fraunhofer.aisec.cpg.graph.expressions.CatchClause;
import de.fraunhofer.aisec.cpg.graph.expressions.DoWhile;
import de.fraunhofer.aisec.cpg.graph.expressions.For;
import de.fraunhofer.aisec.cpg.graph.expressions.ForEach;
import de.fraunhofer.aisec.cpg.graph.expressions.IfElse;
import de.fraunhofer.aisec.cpg.graph.expressions.Switch;
import de.fraunhofer.aisec.cpg.graph.expressions.Try;
import de.fraunhofer.aisec.cpg.graph.expressions.While;
import de.jplag.java_cpg.transformation.Role;
import de.jplag.java_cpg.transformation.TransformationException;
import de.jplag.java_cpg.transformation.matching.pattern.GraphPattern;
import de.jplag.java_cpg.transformation.matching.pattern.Match;
import de.jplag.java_cpg.transformation.matching.pattern.NodePattern;
import de.jplag.java_cpg.transformation.matching.pattern.PatternUtil;

/**
 * Creates a new {@link Node} in the graph. Note: The new {@link Node} needs to be inserted into the graph via other
 * {@link GraphOperation}s.
 * @param sourceGraph the graph
 * @param role the role of the new {@link Node}
 * @param pattern the {@link NodePattern} representing the new {@link Node}
 * @param sourceLocationRole the original node whose location is inherited, or null if none is specified
 * @param tokenIdentityRole the original token occurrence continued by this node, or null if none is specified
 * @param <N> the new {@link Node}'s type
 */
public record CreateNodeOperation<N extends Node>(GraphPattern sourceGraph, Role role, NodePattern<N> pattern, Role sourceLocationRole,
        Role tokenIdentityRole) implements GraphOperation {

    private static final List<Class<? extends Node>> scopedNodeClasses = List.of(Block.class, While.class, DoWhile.class, Assert.class, For.class,
            ForEach.class, Switch.class, Function.class, IfElse.class, CatchClause.class, Record.class, Template.class, Try.class, Namespace.class);

    @Override
    public void resolveAndApply(Match match, TranslationContext ctx, GraphMutationContext mutationContext) {
        N newNode = PatternUtil.instantiate(pattern);
        if (sourceLocationRole != null) {
            Node original = match.get(sourceGraph.getPattern(sourceLocationRole));
            newNode.setLocation(original.getLocation());
        }
        if (tokenIdentityRole != null) {
            Node original = match.get(sourceGraph.getPattern(tokenIdentityRole));
            mutationContext.getTokenIdentities().inherit(original, newNode);
        }
        match.register(pattern, newNode);

        if (scopedNodeClasses.contains(newNode.getClass())) {
            ctx.getScopeManager().enterScope(newNode);
            ctx.getScopeManager().leaveScope(newNode);
        }
    }

    @Override
    public GraphOperation instantiateWildcard(Match match) {
        throw new TransformationException("Cannot instantiate CreateNodeOperation");
    }

    @Override
    public GraphOperation instantiateAnyOfNEdge(Match match) {
        throw new TransformationException("Cannot instantiate CreateNodeOperation");
    }

    @Override
    public boolean isWildcarded() {
        return false;
    }

    @Override
    public boolean isMultiEdged() {
        return false;
    }
}
