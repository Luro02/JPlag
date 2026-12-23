package de.jplag.analysis.attribution;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import de.jplag.JPlagComparison;
import de.jplag.Normalization;
import de.jplag.analysis.CheckpointComparison;
import de.jplag.analysis.Correspondence;
import de.jplag.options.JPlagOptions;

/**
 * Reads the evidence from the comparison itself and from the normalization histories recorded for its submissions.
 */
final class CheckpointTrace implements MatchingTrace {
    private final JPlagComparison comparison;
    private final JPlagOptions options;
    private final ConfigurationComparisons configurations;
    private final Map<Normalization, Set<Correspondence>> selectionsWithout;

    private CheckpointComparison recordedRun;
    private List<NormalizationStep> steps;
    private IllegalArgumentException rejection;

    CheckpointTrace(JPlagComparison comparison, JPlagOptions options, ConfigurationComparisons configurations) {
        this.comparison = comparison;
        this.options = options;
        this.configurations = configurations;
        this.selectionsWithout = new HashMap<>();
    }

    @Override
    public int minimumMatchLength() {
        return options.minimumTokenMatch();
    }

    @Override
    public List<NormalizationStep> steps() {
        // A rejection is remembered, so that the histories are not replayed again for every pair.
        if (steps == null && rejection == null) {
            try {
                recordedRun = new CheckpointComparison(comparison, options);
                steps = stepsOf(recordedRun);
            } catch (IllegalArgumentException exception) {
                rejection = exception;
            }
        }

        if (rejection != null) {
            throw new AttributionUnavailableException("The recorded run is unavailable: " + rejection.getMessage(), rejection);
        }

        return steps;
    }

    @Override
    public boolean isMatchedWithoutEditsOf(Correspondence pair, Normalization normalization) {
        // Throws if there is no recorded run to replay.
        steps();

        return selectionsWithout.computeIfAbsent(normalization, recordedRun::selectionWithout).contains(pair);
    }

    @Override
    public List<Normalization> enabledNormalizations() {
        return configurations.enabledNormalizations();
    }

    @Override
    public boolean isMatchedWith(Correspondence pair, Set<Normalization> normalizations) {
        return configurations.isMatchedWith(comparison, pair, normalizations);
    }

    private static List<NormalizationStep> stepsOf(CheckpointComparison checkpoints) {
        List<NormalizationStep> steps = new ArrayList<>();
        for (int index = 1; index <= checkpoints.normalizationCount(); index++) {
            steps.add(new NormalizationStep(checkpoints.checkpoint(index - 1), checkpoints.checkpoint(index)));
        }
        return steps;
    }
}
