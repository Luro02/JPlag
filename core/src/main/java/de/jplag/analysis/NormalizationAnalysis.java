package de.jplag.analysis;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import de.jplag.JPlag;
import de.jplag.JPlagComparison;
import de.jplag.JPlagResult;
import de.jplag.NormalizableLanguage;
import de.jplag.Normalization;
import de.jplag.analysis.NormalizationSnapshot.Configuration;
import de.jplag.analysis.attribution.AttributionMethod;
import de.jplag.analysis.attribution.AttributionMethods;
import de.jplag.analysis.attribution.AttributionResult;
import de.jplag.analysis.attribution.AttributionUnavailableException;
import de.jplag.analysis.attribution.ConfigurationComparisons;
import de.jplag.analysis.attribution.MatchingTrace;
import de.jplag.exceptions.ExitException;
import de.jplag.options.JPlagOptions;

/**
 * Entry point for analyzing match changes across normalization configurations.
 */
public final class NormalizationAnalysis {
    private static final Logger logger = LoggerFactory.getLogger(NormalizationAnalysis.class);

    private NormalizationAnalysis() {
    }

    /**
     * Runs the analysis and returns the configuration selected for reporting.
     * @param language the configurable language
     * @param options the common run options
     * @return the result selected for reporting
     * @throws ExitException if a configuration fails
     * @throws IllegalArgumentException if the options name no registered attribution method
     */
    public static JPlagResult run(NormalizableLanguage language, JPlagOptions options) throws ExitException {
        // Looked up first, so that an unknown method fails before anything is parsed.
        AttributionMethod method = AttributionMethods.get(options.normalizationAnalysisOptions().attributionMethod());

        var baselineOptions = configure(language, options, List.of(), false);
        var baseline = NormalizationSnapshot.capture(new Configuration("configuration-0", "Baseline", List.of(), false),
                JPlag.prepareSubmissions(baselineOptions));

        List<Normalization> selection = List.copyOf(language.availableNormalizations());
        var reportingOptions = configure(language, options, selection, true);
        JPlagResult result = JPlag.runConfiguration(reportingOptions);
        var configuration = new Configuration("configuration-1", "Fully normalized", selection.stream().map(Normalization::name).toList(), true);
        var reporting = NormalizationSnapshot.capture(configuration, result.getSubmissions());
        result.setNormalizationAnalysis(NormalizationSnapshot.from(List.of(baseline, reporting)));

        // Neither the recorded run nor reruns support these options, so no pair could be attributed.
        if (options.hasBaseCode() || options.mergingOptions().enabled()) {
            logger.warn("Skipping attribution, which does not support base code or match merging");
            return result;
        }

        var reported = result.getComparisons(options.maximumNumberOfComparisons());
        var configurations = new ConfigurationComparisons(language, reportingOptions, selection, reported);
        result.setAttributions(attribute(method, configurations, reported));
        return result;
    }

    private static Map<JPlagComparison, Map<Correspondence, Set<Normalization>>> attribute(AttributionMethod method,
            ConfigurationComparisons configurations, List<JPlagComparison> comparisons) {
        Map<JPlagComparison, Map<Correspondence, Set<Normalization>>> result = new LinkedHashMap<>();
        int unavailablePairs = 0;

        for (JPlagComparison comparison : comparisons) {
            Set<Correspondence> pairs = Correspondence.fromComparison(comparison);
            // The trace is not kept, so the streams it replays can be freed before the next comparison.
            Map<Correspondence, Set<Normalization>> attribution = attributePairs(method, configurations.trace(comparison), comparison, pairs);
            unavailablePairs += pairs.size() - attribution.size();
            result.put(comparison, attribution);
        }

        logger.info("Attributed {} comparisons with {}, {} matched token pairs could not be attributed", comparisons.size(), method.getIdentifier(),
                unavailablePairs);

        return result;
    }

    // Pairs whose attribution is unavailable have no entry in the result.
    private static Map<Correspondence, Set<Normalization>> attributePairs(AttributionMethod method, MatchingTrace trace, JPlagComparison comparison,
            Set<Correspondence> pairs) {
        Map<Correspondence, Set<Normalization>> result = new HashMap<>();

        try {
            AttributionResult attribution = method.attribute(trace);
            for (Correspondence pair : pairs) {
                try {
                    result.put(pair, attribution.normalizationsFor(pair));
                } catch (AttributionUnavailableException exception) {
                    logger.debug("No attribution for {} in {}", pair, comparison, exception);
                }
            }
        } catch (AttributionUnavailableException exception) {
            logger.debug("No attribution for {}", comparison, exception);
        }

        return result;
    }

    private static JPlagOptions configure(NormalizableLanguage language, JPlagOptions options, List<Normalization> normalizations,
            boolean normalize) {
        return options.with().language(language.withNormalizations(normalizations)).normalize(normalize)
                .normalizationAnalysisOptions(options.normalizationAnalysisOptions().withEnabled(true)).build();
    }
}
