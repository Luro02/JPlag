package de.jplag.java_cpg.visitor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import de.fraunhofer.aisec.cpg.TranslationResult;
import de.fraunhofer.aisec.cpg.graph.AstNode;
import de.fraunhofer.aisec.cpg.graph.Node;
import de.fraunhofer.aisec.cpg.graph.declarations.Method;
import de.fraunhofer.aisec.cpg.graph.declarations.Parameter;
import de.fraunhofer.aisec.cpg.graph.expressions.Call;
import de.fraunhofer.aisec.cpg.helpers.SubgraphWalker;

/**
 * This class contains methods to put a call graph oriented order on methods.
 */
public class MethodOrderStrategy {
    private final NodeOrderStrategy nodeOrderStrategy;
    private int index;
    private List<Method> allMethods;

    /**
     * Creates a new {@link MethodOrderStrategy}.
     */
    public MethodOrderStrategy() {
        this.index = 0;
        this.nodeOrderStrategy = new NodeOrderStrategy();
    }

    private static boolean acceptsArgumentCount(Method method, Call call) {
        List<Parameter> parameters = method.getParameters();
        int arguments = call.getArguments().size();
        if (!parameters.isEmpty() && parameters.getLast().isVariadic()) {
            return arguments >= parameters.size() - 1;
        }

        return arguments == parameters.size();
    }

    private void handleNode(Node node, List<Method> callGraphIndex, List<Method> newFunctions) {
        if (!(node instanceof Call call)) {
            return;
        }

        for (Method candidate : getFunctionCandidatesByName(call)) {
            if (candidate.getLocation() == null || !candidate.hasBody()) {
                continue;
            }
            if ((!callGraphIndex.contains(candidate) || callGraphIndex.indexOf(candidate) >= index) && !newFunctions.contains(candidate)) {
                newFunctions.add(candidate);
            }
        }
    }

    private List<Method> getFunctionCandidatesByName(Call call) {
        // Match by local name and argument count so that CPG resolving types between snapshots cannot reorder methods.
        //
        // Argument types and qualified names change while CPG resolves symbols, which would move methods between snapshots.
        // Use only the local name and argument count, even though this also matches same-arity overloads like
        // `f(String)` and `f(int)` and unrelated methods that share their name with a library method.
        String methodName = call.getCallee().getName().getLocalName();

        return allMethods.stream().filter(method -> method.getName().getLocalName().equals(methodName))
                .filter(method -> acceptsArgumentCount(method, call)).toList();
    }

    List<Method> setupMethodCallGraphOrder(TranslationResult result) {
        List<AstNode> astChildren = SubgraphWalker.INSTANCE.flattenAST(result, node -> false);
        List<Method> methods = astChildren.stream().filter(Method.class::isInstance).map(Method.class::cast).toList();
        this.allMethods = methods;

        List<Method> mainMethods = methods.stream().filter(NodeOrderStrategy::isMainMethod).toList();
        List<List<Method>> indices = new ArrayList<>();
        mainMethods.forEach(mainMethod -> {
            List<Method> functionIndex = traverseCallGraph(mainMethod);
            indices.add(functionIndex);
        });
        Optional<List<Method>> maybeLargestIndex = indices.stream().max(Comparator.comparing(List::size));
        if (maybeLargestIndex.isPresent()) {
            List<Method> largestIndex = maybeLargestIndex.get();
            allMethods.stream().filter(m -> !largestIndex.contains(m)).filter(m -> m.getLocation() != null)
                    .sorted(Comparator.comparing(m -> m.getLocation().getRegion())).forEach(largestIndex::add);
            return largestIndex;
        }
        return allMethods;
    }

    private List<Method> traverseCallGraph(Method mainMethod) {
        List<Method> callGraphIndex = new ArrayList<>();
        callGraphIndex.add(mainMethod);

        index = 0;
        List<Method> newFunctions = new ArrayList<>();
        while (index < callGraphIndex.size()) {
            Method next = callGraphIndex.get(index++);
            nodeOrderStrategy.walk(next, node -> handleNode(node, callGraphIndex, newFunctions), node -> {
            });
            callGraphIndex.removeAll(newFunctions);
            callGraphIndex.addAll(index, newFunctions);
            newFunctions.clear();
        }
        return callGraphIndex;

    }

}
