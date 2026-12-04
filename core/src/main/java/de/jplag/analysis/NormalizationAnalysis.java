package de.jplag.analysis;

import java.util.List;

import de.jplag.JPlag;
import de.jplag.JPlagResult;
import de.jplag.NormalizableLanguage;
import de.jplag.Normalization;
import de.jplag.analysis.NormalizationSnapshot.Configuration;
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
        var baselineOptions = configure(language, options, List.of(), false);
        var baseline = NormalizationSnapshot.capture(new Configuration("configuration-0", "Baseline", List.of(), false),
                JPlag.prepareSubmissions(baselineOptions));

        List<Normalization> selection = List.copyOf(language.availableNormalizations());
        JPlagResult result = JPlag.runConfiguration(configure(language, options, selection, true));
        var configuration = new Configuration("configuration-1", "Fully normalized", selection.stream().map(Normalization::name).toList(), true);
        var reporting = NormalizationSnapshot.capture(configuration, result.getSubmissions());
        result.setNormalizationAnalysis(NormalizationSnapshot.from(List.of(baseline, reporting), reporting));
        return result;
    }

    private static JPlagOptions configure(NormalizableLanguage language, JPlagOptions options, List<Normalization> normalizations,
            boolean normalize) {
        return options.with().language(language.withNormalizations(normalizations)).normalize(normalize)
                .normalizationAnalysisOptions(options.normalizationAnalysisOptions().withEnabled(true)).build();
    }
}
