package de.jplag.java_cpg.transformation.matching.edges;

import static de.jplag.java_cpg.transformation.matching.edges.IEdge.EdgeCategory.AST;

import java.util.List;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.Function;

import de.fraunhofer.aisec.cpg.graph.AstNode;
import de.fraunhofer.aisec.cpg.graph.Node;
import de.fraunhofer.aisec.cpg.graph.edges.Edge;
import de.fraunhofer.aisec.cpg.graph.edges.ast.AstEdge;
import de.fraunhofer.aisec.cpg.graph.edges.ast.AstEdges;
import de.fraunhofer.aisec.cpg.helpers.TriConsumer;

/**
 * Describes a one-to-many graph relationship.
 * @param <T> the source node type
 * @param <R> the target node type
 */
public final class CpgMultiEdge<T extends Node, R extends Node> extends AEdge<T, R> {
    private final Function<T, List<R>> getter;
    private final TriConsumer<T, Integer, R> setter;
    private final TriConsumer<T, Integer, R> inserter;
    private final BiConsumer<T, Integer> remover;

    private CpgMultiEdge(Function<T, List<R>> getter, TriConsumer<T, Integer, R> setter, TriConsumer<T, Integer, R> inserter,
            BiConsumer<T, Integer> remover, EdgeCategory category) {
        super(category);
        this.getter = getter;
        this.setter = setter;
        this.inserter = inserter;
        this.remover = remover;
    }

    /**
     * Describes a mutable, ordered AST relationship backed by the parent's concrete edge collection.
     * @param getter obtains the parent's AST edge collection
     * @param <T> the parent node type
     * @param <R> the child node type
     * @return the edge descriptor
     */
    public static <T extends AstNode, R extends AstNode> CpgMultiEdge<T, R> astValued(Function<T, AstEdges<R, AstEdge<R>>> getter) {
        Function<T, List<R>> getNodes = node -> getter.apply(node).stream().map(Edge::getEnd).toList();
        TriConsumer<T, Integer, R> replace = (node, index, child) -> {
            var edges = getter.apply(node);
            var previous = edges.removeAt(index);

            var replacement = new AstEdge<>(node, child);
            replacement.setName(previous.getName());
            replacement.setLabels(previous.getLabels());
            edges.add(index, replacement);
        };
        TriConsumer<T, Integer, R> insert = (node, index, child) -> {
            var edges = getter.apply(node);
            // Constructing even an unattached AstEdge would move the child's backlink.
            Objects.checkIndex(index, edges.size() + 1);
            edges.add(index, child);
        };
        BiConsumer<T, Integer> remove = (node, index) -> {
            var edges = getter.apply(node);
            edges.removeAt(index);
            for (int i = index; i < edges.size(); i++) {
                edges.get(i).setIndex(i);
            }
        };
        return new CpgMultiEdge<>(getNodes, replace, insert, remove, AST);
    }

    /**
     * Describes a read-only relation backed by a CPG edge list, such as invocations or usages.
     * @param getter obtains the edges from the source node
     * @param category the category of the edge
     * @param <T> the source node type
     * @param <R> the target node type
     * @return the new {@link CpgMultiEdge}
     */
    public static <T extends Node, R extends Node> CpgMultiEdge<T, R> edgeValued(Function<T, ? extends List<? extends Edge<R>>> getter,
            EdgeCategory category) {
        Function<T, List<R>> getNodes = (T node) -> getter.apply(node).stream().map(Edge::getEnd).toList();
        TriConsumer<T, Integer, R> readOnly = (node, index, value) -> {
            throw new UnsupportedOperationException("Cannot mutate a read-only edge relation");
        };
        return new CpgMultiEdge<>(getNodes, readOnly, readOnly, (node, index) -> readOnly.accept(node, index, null), category);
    }

    /**
     * Describes a relationship backed by a list of target nodes. Replacement and removal depend on the list; insertion is
     * not supported.
     * @param getter obtains the target nodes from the source node
     * @param category the edge category
     * @param <T> the source node type
     * @param <R> the target node type
     * @return the new {@link CpgMultiEdge}
     */
    public static <T extends Node, R extends Node> CpgMultiEdge<T, R> nodeValued(Function<T, List<R>> getter, EdgeCategory category) {
        TriConsumer<T, Integer, R> insert = (node, index, value) -> {
            throw new UnsupportedOperationException("Insertion requires a concrete AST edge collection");
        };
        return new CpgMultiEdge<>(getter, (node, index, value) -> getter.apply(node).set(index, value), insert,
                (node, index) -> getter.apply(node).remove(index.intValue()), category);
    }

    /**
     * A shorthand to create a node-valued AST {@link CpgMultiEdge}.
     * @param getter obtains the child nodes from the parent
     * @param <T> the parent node type
     * @param <R> the child node type
     * @return the new {@link CpgMultiEdge}
     */
    public static <T extends Node, R extends Node> CpgMultiEdge<T, R> nodeValued(Function<T, List<R>> getter) {
        return nodeValued(getter, AST);
    }

    /**
     * Gets all the targets of this edge, starting from the given concrete source node.
     * @param t the source node
     * @return the target nodes
     */
    public List<R> getAllTargets(T t) {
        return getter.apply(t);
    }

    /**
     * Get the getter function of this multi edge.
     * @return the getter
     */
    public Function<T, List<R>> getter() {
        return getter;
    }

    /**
     * Gets the setter function of this multi edge.
     * @return the setter
     */
    public TriConsumer<T, Integer, R> setter() {
        return setter;
    }

    /**
     * Inserts a target into a concrete AST edge collection and sets its AST parent.
     * @param owner the source node, which becomes the parent
     * @param index the insertion position, or the collection size to append
     * @param child the child node to insert
     * @throws UnsupportedOperationException if the relationship is not backed by a concrete AST edge collection
     */
    public void insert(T owner, int index, R child) {
        inserter.accept(owner, index, child);
    }

    /**
     * Removes the target at the given position. For a concrete AST edge collection, this leaves the child's parent
     * unchanged.
     * @param owner the source node
     * @param index the position of the target to remove
     * @throws UnsupportedOperationException if the relationship does not support removal
     */
    public void remove(T owner, int index) {
        remover.accept(owner, index);
    }

    @Override
    public boolean isEquivalentTo(IEdge<?, ?> other) {
        // true if it is the same edge
        return Objects.equals(this, other);
    }
}
