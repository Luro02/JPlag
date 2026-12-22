package de.jplag.analysis;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

import de.jplag.Normalization;
import de.jplag.Token;

/**
 * The state of a comparison of two submissions after a certain number of normalizations.
 * @param normalization the normalization that ran last before this checkpoint, or null for the baseline
 * @param leftTokens the left submission's immutable token stream
 * @param rightTokens the right submission's immutable token stream
 * @param selection supplies the token pairs matched at this checkpoint, with the original comparison's first submission
 * on the left. The final checkpoint's pairs are those of the original comparison.
 * @param localRuns supplies, for pairs matched by the original comparison, the local run each is part of at this
 * checkpoint, omitting pairs that have none, see {@link LocalRunAnalysis#analyze(Set)}
 */
public record ComparisonCheckpoint(Normalization normalization, List<Token> leftTokens, List<Token> rightTokens,
        Supplier<? extends Set<Correspondence>> selection, Supplier<? extends Map<Correspondence, LocalRun>> localRuns) {
}
