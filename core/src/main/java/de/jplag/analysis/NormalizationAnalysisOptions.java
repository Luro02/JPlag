package de.jplag.analysis;

import de.jplag.analysis.attribution.AttributionMethod;
import de.jplag.analysis.attribution.methods.SelectionGain;

import io.soabase.recordbuilder.core.RecordBuilder;

/**
 * Options for analyzing match changes across normalization configurations, independently of single-run normalization.
 * @param enabled global switch to enable or disable the analysis feature
 * @param attributionMethod the {@link AttributionMethod#getIdentifier() identifier} of the method that names the
 * normalizations responsible for each matched token pair
 */
@RecordBuilder
public record NormalizationAnalysisOptions(boolean enabled, @RecordBuilder.Initializer("DEFAULT_ATTRIBUTION_METHOD") String attributionMethod)
        implements NormalizationAnalysisOptionsBuilder.With {
    /** The attribution method used if none is chosen. */
    public static final String DEFAULT_ATTRIBUTION_METHOD = new SelectionGain().getIdentifier();

    /** Normalization analysis is disabled by default. */
    private static final boolean DEFAULT_ENABLED = false;

    /**
     * Creates options with normalization analysis disabled.
     */
    public NormalizationAnalysisOptions() {
        this(DEFAULT_ENABLED);
    }

    /**
     * Creates options with the default attribution method.
     * @param enabled global switch to enable or disable the analysis feature
     */
    public NormalizationAnalysisOptions(boolean enabled) {
        this(enabled, DEFAULT_ATTRIBUTION_METHOD);
    }
}
