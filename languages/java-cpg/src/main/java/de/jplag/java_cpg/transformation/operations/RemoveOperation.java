package de.jplag.java_cpg.transformation.operations;

import java.util.Objects;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import de.fraunhofer.aisec.cpg.TranslationContext;
import de.fraunhofer.aisec.cpg.graph.AstNode;
import de.fraunhofer.aisec.cpg.graph.Node;
import de.fraunhofer.aisec.cpg.helpers.SubgraphWalker;
import de.jplag.java_cpg.transformation.Casting;
import de.jplag.java_cpg.transformation.TransformationException;
import de.jplag.java_cpg.transformation.matching.edges.AnyOfNEdge;
import de.jplag.java_cpg.transformation.matching.edges.CpgEdge;
import de.jplag.java_cpg.transformation.matching.edges.CpgNthEdge;
import de.jplag.java_cpg.transformation.matching.pattern.Match;
import de.jplag.java_cpg.transformation.matching.pattern.NodePattern;
import de.jplag.java_cpg.transformation.matching.pattern.WildcardGraphPattern;

/**
 * This operation removes a {@link Node} from its AST context.
 * @param <T> the parent {@link Node} type
 * @param <R> the target {@link Node} type
 */
public final class RemoveOperation<T extends Node, R extends Node> extends GraphOperationImpl<T, R> {

    private final boolean disconnectEog;

    /**
     * Creates a new {@link RemoveOperation}.
     * @param sourcePattern The source pattern of which a related node shall be removed
     * @param edge the edge
     * @param disconnectEog if true, the target node is disconnected in the EOG graph
     * @throws TransformationException if the parent node to remove the node from is not specified
     */
    public RemoveOperation(NodePattern<? extends T> sourcePattern, CpgEdge<T, R> edge, boolean disconnectEog) {
        super(sourcePattern, edge);
        this.disconnectEog = disconnectEog;
        if (Objects.isNull(sourcePattern) || Objects.isNull(edge)) {
            throw new TransformationException("Invalid RemoveOperation: the pattern root needs to be wrapped into a WildcardParentPattern.");
        }
    }

    private static final Logger logger;

    static {
        logger = LoggerFactory.getLogger(RemoveOperation.class);

    }

    @Override
    public void resolveAndApply(Match match, TranslationContext ctx, GraphMutationContext mutationContext) {
        T parent = match.get(parentPattern);
        R element = edge.getter().apply(parent);
        apply(parent, element, edge, disconnectEog, mutationContext);
    }

    /**
     * Applies a {@link RemoveOperation} to the given nodes.
     * @param <T> the target node type
     * @param <R> the target node type
     * @param target the target node
     * @param child the related node
     * @param edge the edge
     * @param disconnectEog if true, the target node will be disconnected from the EOG graph
     * @param mutationContext graph mutation state owned by this translation
     * @throws TransformationException if the slot no longer contains the supplied child
     */
    public static <T extends Node, R extends Node> void apply(T target, R child, CpgEdge<T, R> edge, boolean disconnectEog,
            GraphMutationContext mutationContext) {
        if (edge.getRelated(target) != child) {
            throw new TransformationException("Cannot remove a child that is no longer in the matched slot");
        }
        if (child == null) {
            return;
        }

        if (edge instanceof CpgNthEdge<T, R> nthEdge) {
            logger.debug("Remove {} (Element no. {} of {})", child, nthEdge.getIndex(), target);
            nthEdge.getMultiEdge().remove(target, nthEdge.getIndex());
        } else {
            logger.debug("Remove {}", child);
            edge.setter().accept(target, null);
        }
        if (edge.isAst() && target instanceof AstNode owner) {
            clearDetachedParent(owner, child);
        }

        if (!disconnectEog) {
            return;
        }

        TransformationUtil.removeFromEog((AstNode) child, mutationContext);
    }

    static void clearDetachedParent(AstNode owner, Node child) {
        // A branch swap can retain the same child in a different slot of the old owner.
        if (child.getAstParent() == owner && SubgraphWalker.getAstChildren(owner, ignored -> false).stream().noneMatch(node -> node == child)) {
            child.setAstParent(null);
        }
    }

    @Override
    public GraphOperation instantiateWildcard(Match match) {
        WildcardGraphPattern.ParentNodePattern<R> wcParent = Casting.castParentNodePattern(parentPattern);
        return match.instantiateGraphOperation(wcParent, this);

    }

    /**
     * Instantiates a concrete {@link RemoveOperation} realizing a transformation involving a wildcard match.
     * @param pattern the parent node pattern
     * @param edge the concrete edge
     * @param <T2> the concrete node pattern type
     * @return the remove operation
     */
    public <T2 extends Node> RemoveOperation<T2, R> fromWildcardMatch(NodePattern<? extends T2> pattern, CpgEdge<T2, R> edge) {
        return new RemoveOperation<>(pattern, edge, this.disconnectEog);
    }

    @Override
    public GraphOperation instantiateAnyOfNEdge(Match match) {
        AnyOfNEdge<T, R> anyOfNEdge = (AnyOfNEdge<T, R>) edge;
        return new RemoveOperation<>(parentPattern, match.getEdge(this.parentPattern, anyOfNEdge), this.disconnectEog);
    }

}
