package de.jplag.analysis.attribution;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

class AttributionMethodsTest {
    @Test
    void findsEveryMethodUnderItsIdentifier() {
        Map<String, Class<?>> classes = new HashMap<>();
        AttributionMethods.available().forEach((identifier, method) -> classes.put(identifier, method.getClass()));

        assertEquals(Map.of("capped-run-growth", CappedRunGrowth.class, "direct-attribution", DirectAttribution.class, "last-entry", LastEntry.class,
                "leave-one-out", LeaveOneOut.class, "leave-one-out-or-last-entry", LeaveOneOutOrLastEntry.class, "replay-ablation",
                ReplayAblation.class, "selection-gain", SelectionGain.class), classes);
    }
}
