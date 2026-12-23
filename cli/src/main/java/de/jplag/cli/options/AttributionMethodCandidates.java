package de.jplag.cli.options;

import java.util.Iterator;

import de.jplag.analysis.attribution.AttributionMethods;

/**
 * Helper class for picocli to find all available attribution methods.
 */
public class AttributionMethodCandidates implements Iterable<String> {
    @Override
    public Iterator<String> iterator() {
        return AttributionMethods.available().keySet().iterator();
    }
}
