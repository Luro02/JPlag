package de.jplag.analysis.attribution;

import java.util.Map;
import java.util.ServiceLoader;
import java.util.TreeMap;

/**
 * Lists the attribution methods that are registered as services, see {@link AttributionMethod}.
 */
public final class AttributionMethods {
    private AttributionMethods() {
    }

    /**
     * Loads the attribution methods that are registered as services.
     * @return all registered methods, keyed by their {@link AttributionMethod#getIdentifier() identifier}, sorted by
     * identifier
     * @throws IllegalStateException if two registered methods have the same identifier
     */
    public static Map<String, AttributionMethod> available() {
        Map<String, AttributionMethod> methods = new TreeMap<>();
        for (AttributionMethod method : ServiceLoader.load(AttributionMethod.class)) {
            if (methods.put(method.getIdentifier(), method) != null) {
                throw new IllegalStateException("Two attribution methods have the identifier " + method.getIdentifier());
            }
        }

        return methods;
    }

    /**
     * Looks up an attribution method by its identifier.
     * @param identifier the {@link AttributionMethod#getIdentifier() identifier} of a registered method
     * @return the method with that identifier
     * @throws IllegalArgumentException if no registered method has the identifier. The message lists the available ones.
     */
    public static AttributionMethod get(String identifier) {
        Map<String, AttributionMethod> methods = available();
        AttributionMethod method = methods.get(identifier);
        if (method == null) {
            throw new IllegalArgumentException(
                    "Unknown attribution method '%s'. Available methods: %s".formatted(identifier, String.join(", ", methods.keySet())));
        }

        return method;
    }
}
