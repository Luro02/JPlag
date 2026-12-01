package de.jplag;

import java.io.File;
import java.util.List;
import java.util.Set;

/**
 * A {@link Language} that has configurable {@link Normalization}s that can be selectively enabled or disabled.
 * Obligatory preparation remains enabled independently of the selection.
 * <p>
 * A normalizable language must assign token identities before recording any token sequence. Identities must be non-null
 * and unique within each token sequence and reproducible across independent executions of the same submission,
 * regardless of the enabled normalizations.
 * <p>
 * A token occurrence that persists through normalization must retain its identity, even if its type, position in the
 * token sequence, or source region changes. Newly introduced token occurrences must receive distinct identities.
 */
public interface NormalizableLanguage extends Language {
    /**
     * Returns the selectable normalizations in their recommended execution order, excluding obligatory preparation. Each
     * normalization has a name unique within this language.
     * @return the ordered catalogue of supported normalizations
     */
    List<Normalization> availableNormalizations();

    /**
     * Returns an independently configured language with only the selected optional normalizations enabled, retaining
     * obligatory preparation and leaving this instance unchanged. Selection order is preserved subject to the language's
     * execution-phase constraints. The selection is applied when {@link #parse(Set, boolean)} is called with
     * {@code normalize=true}; {@code normalize=false} disables optional normalization regardless of the selection.
     * @param enabledNormalizations the ordered normalizations to enable, drawn from {@link #availableNormalizations()}; an
     * empty list disables all optional normalizations
     * @return an independent copy with the selected normalizations
     * @throws IllegalArgumentException if a selected normalization is not supported
     */
    NormalizableLanguage withNormalizations(List<? extends Normalization> enabledNormalizations);

    /**
     * Parses the files and records changes made during this parse. Initialize the recorder even when optional normalization
     * is disabled.
     * @param files the files of one submission
     * @param normalize whether to run the configured optional normalizations
     * @param recorder the recorder for this parse, or {@link NormalizationRecorder#DISABLED}
     * @return the final token stream produced by the language
     * @throws ParsingException if the files cannot be parsed
     */
    List<Token> parse(Set<? extends File> files, boolean normalize, NormalizationRecorder recorder) throws ParsingException;
}
