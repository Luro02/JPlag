package de.jplag.analysis;

import java.util.List;

import de.jplag.JPlag;
import de.jplag.JPlagResult;
import de.jplag.NormalizableLanguage;
import de.jplag.Normalization;
import de.jplag.exceptions.ExitException;
import de.jplag.options.JPlagOptions;

/**
 * Entry point for analyzing match changes across normalization configurations.
 */
public final class NormalizationAnalysis {
    private NormalizationAnalysis() {
    }

    /**
     * Runs the analysis and returns the configuration selected for reporting.
     * @param language the configurable language
     * @param options the common run options
     * @return the result selected for reporting
     * @throws ExitException if a configuration fails
     */
    public static JPlagResult run(NormalizableLanguage language, JPlagOptions options) throws ExitException {
        Result analysis = analyze(language, options);
        JPlagResult result = analysis.reportingRun().result();
        result.setNormalizationAnalysis(NormalizationSnapshot.from(analysis));
        return result;
    }

    /**
     * Captures the results of both normalization configurations.
     * @param language the configurable language
     * @param options the common run options
     * @return the captured runs and the result selected for reporting
     * @throws ExitException if a configuration fails
     */
    public static Result analyze(NormalizableLanguage language, JPlagOptions options) throws ExitException {
        // TODO: Disable token normalizations in the baseline as well.
        var baseline = execute(language, options, List.of(), false);
        var fullyEnabled = execute(language, options, List.copyOf(language.availableNormalizations()), true);
        return new Result(List.of(baseline, fullyEnabled), fullyEnabled);
    }

    private static ConfigurationResult execute(NormalizableLanguage language, JPlagOptions options, List<Normalization> normalizations,
            boolean normalize) throws ExitException {
        var configuredOptions = options.with().language(language.withNormalizations(normalizations)).normalize(normalize)
                .normalizationAnalysisOptions(options.normalizationAnalysisOptions().withEnabled(true)).build();
        return new ConfigurationResult(normalizations, JPlag.runConfiguration(configuredOptions));
    }

    /**
     * Results of the configurations run by the analysis.
     * @param runs the configurations in execution order
     * @param reportingRun the configuration used to produce the report
     */
    public record Result(List<ConfigurationResult> runs, ConfigurationResult reportingRun) {
        /**
         * Takes an immutable snapshot of the run order.
         * @param runs the configurations in execution order
         * @param reportingRun the configuration used to produce the report
         */
        public Result {
            runs = List.copyOf(runs);
        }
    }
}
