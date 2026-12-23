package de.jplag.analysis.attribution;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

import de.jplag.analysis.attribution.methods.CappedRunGrowth;
import de.jplag.analysis.attribution.methods.DirectAttribution;
import de.jplag.analysis.attribution.methods.DirectAttributionWithMoves;
import de.jplag.analysis.attribution.methods.LastEntry;
import de.jplag.analysis.attribution.methods.LeaveOneOut;
import de.jplag.analysis.attribution.methods.LeaveOneOutOrLastEntry;
import de.jplag.analysis.attribution.methods.ReplayAblation;
import de.jplag.analysis.attribution.methods.SelectionGain;

class AttributionMethodsTest {
    @Test
    void findsEveryMethodUnderItsIdentifier() {
        Map<String, Class<?>> classes = new HashMap<>();
        AttributionMethods.available().forEach((identifier, method) -> classes.put(identifier, method.getClass()));

        assertEquals(Map.of("capped-run-growth", CappedRunGrowth.class, "direct-attribution", DirectAttribution.class,
                "direct-attribution-with-moves", DirectAttributionWithMoves.class, "last-entry", LastEntry.class, "leave-one-out", LeaveOneOut.class,
                "leave-one-out-or-last-entry", LeaveOneOutOrLastEntry.class, "replay-ablation", ReplayAblation.class, "selection-gain",
                SelectionGain.class), classes);
    }
}
