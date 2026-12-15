package de.jplag.java_cpg.transformation.matching.edges;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import org.jetbrains.annotations.NotNull;

import de.fraunhofer.aisec.cpg.graph.Name;
import de.fraunhofer.aisec.cpg.graph.Node;
import de.fraunhofer.aisec.cpg.graph.declarations.Field;
import de.fraunhofer.aisec.cpg.graph.declarations.Record;
import de.fraunhofer.aisec.cpg.graph.edges.flows.Dataflow;
import de.fraunhofer.aisec.cpg.graph.expressions.MemberAccess;
import de.fraunhofer.aisec.cpg.graph.expressions.Reference;
import de.fraunhofer.aisec.cpg.graph.scopes.Scope;

/**
 * This class provides auxiliary methods to build edges.
 */
public final class EdgeUtil {

    private EdgeUtil() {
    }

    /**
     * Gets the {@link Record} that a {@link Node} is located in.
     * @param node a node
     * @return the record declaration
     */
    public static Record getRecord(Node node) {

        Scope scope = node.getScope();
        while (!Objects.isNull(scope)) {
            if (scope.getAstNode() instanceof Record classDecl) {
                return classDecl;
            }
            scope = scope.getParent();
        }
        return null;
    }

    static Record getOnlyUsingRecord(Field field) {
        Record usingRecord = null;
        for (Reference usage : field.getUsages()) {
            Record owner = getRecord(usage);
            if (usage.getRefersTo() != field || owner == null || usingRecord != null && owner != usingRecord) {
                return null;
            }
            usingRecord = owner;
        }
        return usingRecord;
    }

    /**
     * Checks that any receiver still present in the graph is a reference to the field's declaring class, not an expression
     * whose evaluation must be preserved.
     * @param field the field to be moved
     * @return whether its usages can be requalified after the move
     */
    public static boolean canRequalifyFieldUsages(Field field) {
        Node owner = field.getAstParent();
        return field.getUsages().stream().allMatch(usage -> !(usage instanceof MemberAccess member)
                || member.getBase() instanceof Reference base && !(base instanceof MemberAccess) && base.getRefersTo() == owner);
    }

    static void requalifyField(Field field, Record owner) {
        Name ownerName = owner.getName();
        Name fieldName = new Name(field.getName().getLocalName(), ownerName, ownerName.getDelimiter());
        List<Reference> usages = List.copyOf(field.getUsages());

        // DFG edges can be stored in hash sets, and their hashes depend on the names of their endpoints.
        Set<Dataflow> dataflows = Collections.newSetFromMap(new IdentityHashMap<>());
        collectDataflows(field, dataflows);
        for (Reference usage : usages) {
            collectDataflows(usage, dataflows);
            if (usage instanceof MemberAccess member) {
                collectDataflows(member.getBase(), dataflows);
            }
        }
        dataflows.forEach(edge -> edge.getStart().getNextDFGEdges().remove(edge));

        field.setName(fieldName);
        for (Reference usage : usages) {
            if (usage instanceof MemberAccess member) {
                var base = (Reference) member.getBase();
                base.setRefersTo(owner);
                base.setName(ownerName);
                base.setType(owner.toType());
            }
            usage.setName(fieldName);
        }
        dataflows.forEach(edge -> edge.getStart().getNextDFGEdges().add(edge));
    }

    private static void collectDataflows(Node node, Set<Dataflow> dataflows) {
        dataflows.addAll(node.getPrevDFGEdges());
        dataflows.addAll(node.getNextDFGEdges());
    }

    @NotNull
    static String getLocalName(Node n) {
        return n.getName().getLocalName();
    }

}
