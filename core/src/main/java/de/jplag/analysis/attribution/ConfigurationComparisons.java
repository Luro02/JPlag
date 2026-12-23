package de.jplag.analysis.attribution;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import de.jplag.JPlagComparison;
import de.jplag.NormalizableLanguage;
import de.jplag.Normalization;
import de.jplag.Submission;
import de.jplag.SubmissionSet;
import de.jplag.SubmissionState;
import de.jplag.analysis.Correspondence;
import de.jplag.comparison.GreedyStringTiling;
import de.jplag.comparison.TokenSequenceMapper;
import de.jplag.exceptions.ExitException;
import de.jplag.options.JPlagOptions;

/**
 * Provides a {@link MatchingTrace} for each comparison of a finished run.
 * <p>
 * To tell what is matched with only some normalizations enabled, the submissions are parsed and compared again, so
 * their files must still be readable at that time. The instance and its traces are not thread-safe.
 */
public final class ConfigurationComparisons {
    private static final Logger logger = LoggerFactory.getLogger(ConfigurationComparisons.class);

    private final NormalizableLanguage language;
    private final JPlagOptions options;
    private final List<Normalization> enabledNormalizations;
    private final List<JPlagComparison> comparisons;
    private final Map<List<Normalization>, Run> runs;

    /**
     * Prepares the comparisons of a finished run for attribution. Submissions are only parsed again when a method needs a
     * rerun.
     * @param language the language to configure for the reruns. Reruns are unavailable if it requires core normalization.
     * @param options the options of the finished run. Reruns are unavailable if they enable base code or match merging.
     * @param enabledNormalizations the normalizations enabled in the finished run, in their configured order
     * @param comparisons the comparisons to explain. Their submissions need a normalization history only for methods that
     * use the recorded run.
     */
    public ConfigurationComparisons(NormalizableLanguage language, JPlagOptions options, List<Normalization> enabledNormalizations,
            List<JPlagComparison> comparisons) {
        this.language = language;
        this.options = options;
        this.enabledNormalizations = enabledNormalizations;
        this.comparisons = comparisons;
        this.runs = new HashMap<>();
    }

    /**
     * Creates the trace that attribution methods use to examine one comparison. Traces of the same instance share their
     * reruns.
     * @param comparison one of the comparisons to explain
     * @return a new trace of the comparison
     */
    public MatchingTrace trace(JPlagComparison comparison) {
        return new CheckpointTrace(comparison, options, this);
    }

    List<Normalization> enabledNormalizations() {
        return enabledNormalizations;
    }

    boolean isMatchedWith(JPlagComparison comparison, Correspondence pair, Set<Normalization> normalizations) {
        List<Normalization> subset = enabledNormalizations.stream().filter(normalizations::contains).toList();
        // The pair is part of the original comparison, which had all normalizations enabled.
        if (subset.equals(enabledNormalizations)) {
            return true;
        }

        Run run = runs.computeIfAbsent(subset, this::run);
        Set<Correspondence> lost = run.lost().get(comparison);
        if (lost == null) {
            throw new AttributionUnavailableException("No result for %s with normalizations %s".formatted(comparison, names(subset)), run.failure());
        }

        return !lost.contains(pair);
    }

    private Run run(List<Normalization> subset) {
        try {
            return new Run(lostPairs(subset), null);
        } catch (ExitException | RuntimeException exception) {
            logger.warn("Comparing with normalizations {} failed", names(subset), exception);
            return new Run(Map.of(), exception);
        }
    }

    // Comparisons without an entry in the result have a submission that could not be parsed.
    private Map<JPlagComparison, Set<Correspondence>> lostPairs(List<? extends Normalization> subset) throws ExitException {
        if (options.hasBaseCode() || options.mergingOptions().enabled() || language.requiresCoreNormalization()) {
            throw new IllegalArgumentException("Configuration comparisons require GST without base code, match merging or core normalization");
        }

        JPlagOptions configuration = options.with().language(language.withNormalizations(subset)).debugParser(false).analyzeComments(false)
                .normalizationAnalysisOptions(options.normalizationAnalysisOptions().withEnabled(false)).build();
        Map<Submission, Submission> submissions = unparsedSubmissions(configuration);

        // The set parses the submissions. They become unreachable, and can be freed, when this method returns.
        var parsed = new SubmissionSet(new ArrayList<>(submissions.values()), null, configuration);
        var algorithm = new GreedyStringTiling(configuration, new TokenSequenceMapper(parsed));

        Map<JPlagComparison, Set<Correspondence>> result = new HashMap<>();
        for (JPlagComparison comparison : comparisons) {
            Submission left = submissions.get(comparison.firstSubmission());
            Submission right = submissions.get(comparison.secondSubmission());
            Set<Correspondence> original = Correspondence.fromComparison(comparison);

            // A submission below the minimum match length cannot be part of a match.
            if (left.getState() == SubmissionState.TOO_SMALL || right.getState() == SubmissionState.TOO_SMALL) {
                result.put(comparison, original);
            } else if (left.getState() == SubmissionState.VALID && right.getState() == SubmissionState.VALID) {
                // The algorithm may swap the submissions, so the orientation of the original comparison is passed on.
                Set<Correspondence> selection = Correspondence.fromComparison(algorithm.compare(left, right), left);
                result.put(comparison, original.stream().filter(Predicate.not(selection::contains)).collect(Collectors.toSet()));
            }
        }

        return result;
    }

    // Each submission is parsed once per configuration, even if it is part of several comparisons.
    private Map<Submission, Submission> unparsedSubmissions(JPlagOptions configuration) {
        Map<Submission, Submission> result = new LinkedHashMap<>();

        for (JPlagComparison comparison : comparisons) {
            for (Submission original : List.of(comparison.firstSubmission(), comparison.secondSubmission())) {
                result.computeIfAbsent(original,
                        _ -> new Submission(original.getName(), original.getRoot(), original.isNew(), original.getFiles(), configuration.language()));
            }
        }

        return result;
    }

    private static List<String> names(List<? extends Normalization> normalizations) {
        return normalizations.stream().map(Normalization::name).toList();
    }

    // The failure is null if the configuration ran, even if single submissions could not be parsed.
    private record Run(Map<JPlagComparison, Set<Correspondence>> lost, Exception failure) {
    }
}
