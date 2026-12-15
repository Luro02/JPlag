package de.jplag.java_cpg.visitor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import de.fraunhofer.aisec.cpg.TranslationResult;
import de.fraunhofer.aisec.cpg.graph.AstNode;
import de.fraunhofer.aisec.cpg.graph.Name;
import de.fraunhofer.aisec.cpg.graph.Node;
import de.fraunhofer.aisec.cpg.graph.declarations.Constructor;
import de.fraunhofer.aisec.cpg.graph.declarations.Method;
import de.fraunhofer.aisec.cpg.graph.declarations.Parameter;
import de.fraunhofer.aisec.cpg.graph.declarations.Record;
import de.fraunhofer.aisec.cpg.graph.expressions.Call;
import de.fraunhofer.aisec.cpg.graph.expressions.Expression;
import de.fraunhofer.aisec.cpg.graph.types.ObjectType;
import de.fraunhofer.aisec.cpg.graph.types.ParameterizedType;
import de.fraunhofer.aisec.cpg.graph.types.PointerType;
import de.fraunhofer.aisec.cpg.graph.types.Type;
import de.fraunhofer.aisec.cpg.graph.types.UnknownType;
import de.fraunhofer.aisec.cpg.helpers.SubgraphWalker;

/**
 * This class contains methods to put a call graph oriented order on methods.
 */
public class MethodOrderStrategy {
    private static final Logger logger = LoggerFactory.getLogger(MethodOrderStrategy.class);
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

    private static List<Method> getFunctionCandidates(Method methodDeclaration, Call call) {

        Record recordDeclaration = methodDeclaration.getRecordDeclaration();
        if (Objects.isNull(recordDeclaration)) {
            return List.of();
        }
        List<Method> candidates;
        if (methodDeclaration instanceof Constructor constructor) {
            // CPG cannot handle super constructor calls at the moment
            // we have to find a candidate ourselves
            if (call.getCode() != null && call.getCode().startsWith("super")) {
                // already filtered
                return getSuperConstructorCandidates(constructor, call);
            } else {
                candidates = new ArrayList<>(recordDeclaration.getConstructors());
            }
        } else {
            candidates = recordDeclaration.getMethods().stream().filter(m -> m.getName().equals(methodDeclaration.getName()))
                    .collect(Collectors.toCollection(ArrayList::new));
            // add overriding methods
            List.copyOf(candidates).stream().map(Method::getOverriddenBy).flatMap(List::stream).map(Method.class::cast).forEach(candidates::add);
        }

        return candidates.stream().filter(m -> m.getLocation() != null).filter(m -> m.getBody() != null).filter(m -> hasSignature(m, call)).toList();
    }

    private static boolean hasSignature(Method m, Call call) {
        List<Expression> arguments = call.getArguments();
        List<Parameter> parameters = m.getParameters();

        if (arguments.size() < parameters.size())
            return false;
        for (int i = 0; i < parameters.size(); i++) {
            Expression argument = arguments.get(i);
            Parameter parameter = parameters.get(i);

            Type argumentType = argument.getType();
            Type parameterType = parameter.getType();
            if (!(argumentType instanceof UnknownType) && !(argumentType instanceof ParameterizedType) && !isGeneric(parameterType)
                    && !isTypeCompatible(argumentType, parameterType))
                return false;

        }
        return true;

    }

    private static boolean isTypeCompatible(Type type, Type target) {
        if (isSimilar(type, target))
            return true;
        if (!(type instanceof ObjectType oType && target instanceof ObjectType oTarget && oType.getRecordDeclaration() != null
                && oTarget.getRecordDeclaration() != null))
            return false;

        // Names without a package, such as type parameters, default-package classes and unresolved types, match any type as an
        // approximation. Primitive names also lack a package, but they take this shortcut only against another primitive.
        // Otherwise
        // an int would match List whenever CPG infers a record for List, which CPG 11 does far more often than 8.3.0.
        Name typeName = oType.getName();
        if (typeName.toString().equals("java.lang.Object") || (typeName.getParent() == null && (!oType.isPrimitive() || oTarget.isPrimitive())))
            return true;
        Name targetName = oTarget.getName();
        if (targetName.toString().equals("java.lang.Object") || (targetName.getParent() == null && (!oTarget.isPrimitive() || oType.isPrimitive())))
            return true;

        List<Type> superTypes = oType.getRecordDeclaration().getSuperTypes();
        List<Type> superTargets = oTarget.getRecordDeclaration().getSuperTypes();

        return superTypes.stream().anyMatch(t -> isTypeCompatible(t, target)) || superTargets.stream().anyMatch(t -> isTypeCompatible(type, t));
    }

    private static boolean isSimilar(Type type, Type target) {
        // CPG 8.3.0 PointerType.kt:109–115 checks against the target's root before allowing even equal pointers.
        if (type instanceof PointerType pointer
                && (!(target instanceof PointerType targetPointer) || pointer.getReferenceDepth() != targetPointer.getReferenceDepth()
                        || !isSimilar(pointer.getElementType(), targetPointer.getRoot()))) {
            return false;
        }

        // CPG 8.3.0 Type.kt:186–190 accepts equal root names even when the types are not equal.
        return type.equals(target) || (target != null && type.getRoot().getName().equals(target.getRoot().getName()));
    }

    private static boolean isGeneric(Type type) {
        if (type instanceof ParameterizedType)
            return true;

        if (!(type instanceof ObjectType objectType))
            return false;

        // primitive types are subclasses of ObjectType
        if (type.getClass() != ObjectType.class)
            return false;

        // sufficient approximation: type arguments are unqualified -> no parent package
        boolean isTypeArgument = Objects.isNull(objectType.getName().getParent());
        if (isTypeArgument)
            return true;

        Record recordDeclaration = objectType.getRecordDeclaration();
        if (Objects.isNull(recordDeclaration))
            return false;
        String code = recordDeclaration.getCode();
        if (Objects.isNull(code))
            return false;
        OptionalInt cutOffIndex = Stream.of("{", "implements", "extends").mapToInt(code::indexOf).filter(i -> i > 0).min();
        if (cutOffIndex.isEmpty()) {
            return false;
        }
        String firstLine = code.substring(0, cutOffIndex.getAsInt());
        // does it contain an angle bracket as a start for type parameters?
        return firstLine.contains("<");
    }

    private static List<Method> getSuperConstructorCandidates(Method methodDeclaration, Call call) {
        Record recordDeclaration = methodDeclaration.getRecordDeclaration();
        if (recordDeclaration == null)
            return List.of();

        List<Record> superClassDeclarations = new ArrayList<>();
        superClassDeclarations.add(recordDeclaration);
        do {
            Record superClassDeclaration = superClassDeclarations.removeFirst();
            List<Method> candidates = superClassDeclaration.getConstructors().stream()
                    .filter(constructor -> isImplicitStandardConstructor(constructor) || constructor.getLocation() != null)
                    .filter(constructor -> hasSignature(constructor, call)).map(Method.class::cast).toList();
            if (!candidates.isEmpty()) {
                return candidates;
            }
            Set<Record> superTypes = superClassDeclaration.getSuperTypeDeclarations();
            superClassDeclarations.addAll(superTypes);
        } while (!superClassDeclarations.isEmpty());
        return List.of();
    }

    private static boolean isImplicitStandardConstructor(Constructor constructor) {
        return constructor.getParameters().isEmpty() && constructor.getLocation() == null;
    }

    private void handleNode(Node node, List<Method> callGraphIndex, List<Method> newFunctions) {
        if (!(node instanceof Call call) || call.getName().toString().startsWith("java")) {
            return;
        }

        /*
         * Due to the DeclarationHandler/ExpressionHandler and JavaParser not delivering all necessary information, we may need
         * to reconstruct which methods are being referred to here.
         */
        List<Method> invokes = getFunctionCandidatesByName(call);

        List<Method> candidates = invokes.stream().flatMap(it -> getFunctionCandidates(it, call).stream()).toList();
        if (candidates.isEmpty()) {
            // calls to supertype methods for custom implementations of Java API classes will not be found – that's fine.
            logger.warn("No candidate for {}", call);
        }
        candidates.forEach(candidate -> {
            if ((!callGraphIndex.contains(candidate) || callGraphIndex.indexOf(candidate) >= index) && !newFunctions.contains(candidate)) {
                newFunctions.add(candidate);
            }
        });

    }

    private List<Method> getFunctionCandidatesByName(Call call) {
        if (Objects.isNull(call.getCallee())) {
            return List.of();
        }
        String methodName = call.getCallee().getName().getLocalName();

        List<Method> candidatesWithSameName = allMethods.stream().filter(method -> method.getName().getLocalName().equals(methodName)).toList();
        return candidatesWithSameName.stream().filter(method -> hasSignature(method, call)).toList();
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
