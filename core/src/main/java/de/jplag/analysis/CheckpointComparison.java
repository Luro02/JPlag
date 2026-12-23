package de.jplag.analysis;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import de.jplag.JPlagComparison;
import de.jplag.Normalization;
import de.jplag.Submission;
import de.jplag.Token;
import de.jplag.analysis.history.NormalizationHistory;
import de.jplag.analysis.history.NormalizationHistory.Checkpoint;
import de.jplag.comparison.GreedyStringTiling;
import de.jplag.comparison.TokenSequenceMapper;
import de.jplag.options.JPlagOptions;

/**
 * Compares two submissions at different stages of normalization to determine how their matches change as normalizations
 * are applied.
 */
public final class CheckpointComparison {
    private final JPlagComparison production;
    private final JPlagOptions options;
    private final List<ComparisonCheckpoint> checkpoints;

    /**
     * Replays both submissions' normalization histories to reconstruct their token streams after each normalization.
     * @param production the original comparison of the fully normalized submissions
     * @param options the options used for the original comparison
     * @throws IllegalArgumentException if the histories are missing, incompatible or inconsistent with the final token
     * streams, or if base code or match merging is enabled
     */
    public CheckpointComparison(JPlagComparison production, JPlagOptions options) {
        // TODO: This is only temporary, remove this restriction later
        if (options.hasBaseCode() || options.mergingOptions().enabled()) {
            throw new IllegalArgumentException("Checkpoint comparison requires GST without base code or match merging");
        }

        this.production = production;
        this.options = options;

        var left = checkpointsFor(production.firstSubmission());
        var right = checkpointsFor(production.secondSubmission());

        if (left.size() != right.size()) {
            throw new IllegalArgumentException("Normalization histories have different normalization counts");
        }
        checkpoints = new ArrayList<>(left.size());
        var productionSelection = memoize(() -> Correspondence.fromComparison(production));
        for (int index = 0; index < left.size(); index++) {
            var first = left.get(index);
            var second = right.get(index);
            if (!Objects.equals(first.normalization(), second.normalization())) {
                throw new IllegalArgumentException("Normalization histories have different normalizations");
            }

            // Checkpoints with unchanged streams share what is computed for them. Equal token types can hide reordered
            // identities, but replay shares the same immutable list when a normalization made no edits.
            var previous = index == 0 ? null : checkpoints.getLast();
            boolean unchanged = previous != null && first.tokens() == previous.leftTokens() && second.tokens() == previous.rightTokens();

            Supplier<? extends Set<Correspondence>> selection;
            // The final selection always comes from production, even when the last normalization made no edits.
            if (index == left.size() - 1) {
                selection = productionSelection;
            } else if (unchanged) {
                selection = previous.selection();
            } else {
                selection = memoize(() -> replay(first.tokens(), second.tokens()).selection());
            }
            Supplier<? extends Map<Correspondence, LocalRun>> localRuns = unchanged ? previous.localRuns()
                    : memoize(() -> new LocalRunAnalysis(first.tokens(), second.tokens()).analyze(productionSelection.get()));

            checkpoints.add(new ComparisonCheckpoint(first.normalization(), first.tokens(), second.tokens(), selection, localRuns));
        }
    }

    // TODO: The unpacking of history from submission then repacking feels redundant

    private static List<Checkpoint> checkpointsFor(Submission submission) {
        var checkpoints = historyOf(submission).checkpoints();

        List<Token> production = submission.getTokenList();
        List<Token> replay = checkpoints.getLast().tokens();
        // Core normalization can change the submission after the language finishes recording.
        if (production.size() != replay.size()) {
            throw new IllegalArgumentException("Replay differs from production");
        }
        for (int index = 0; index < replay.size(); index++) {
            Token actual = production.get(index);
            Token recorded = replay.get(index);
            if (!actual.identity().equals(recorded.identity()) || !actual.getType().equals(recorded.getType())) {
                throw new IllegalArgumentException("Replay differs from production");
            }
        }

        for (Checkpoint checkpoint : checkpoints) {
            requireTerminatingToken(checkpoint.tokens());
        }

        return checkpoints;
    }

    private static NormalizationHistory historyOf(Submission submission) {
        return submission.getNormalizationHistory()
                .orElseThrow(() -> new IllegalArgumentException("Normalization History is required for checkpoint comparison"));
    }

    // GST stops extending a match at an excluded token without checking the array bounds.
    private static void requireTerminatingToken(List<? extends Token> tokens) {
        if (tokens.isEmpty() || !tokens.getLast().getType().isExcludedFromMatching()) {
            throw new IllegalArgumentException("Token stream lacks a terminating excluded token");
        }
    }

    /**
     * @return the number of recorded normalizations, excluding the baseline
     */
    public int normalizationCount() {
        return checkpoints.size() - 1;
    }

    /**
     * @param completedNormalizations the checkpoint, as in {@link #compareAt(int)}
     * @return the state of the comparison at that checkpoint
     */
    public ComparisonCheckpoint checkpoint(int completedNormalizations) {
        return checkpoints.get(completedNormalizations);
    }

    /**
     * Repeats the comparison using the token streams at the specified checkpoint.
     * @param completedNormalizations the number of normalizations applied, from zero for the baseline to
     * {@link #normalizationCount()} for the final checkpoint
     * @return the comparison at that checkpoint
     * @throws IndexOutOfBoundsException if the checkpoint does not exist
     */
    public JPlagComparison compareAt(int completedNormalizations) {
        var checkpoint = checkpoint(completedNormalizations);
        return replay(checkpoint.leftTokens(), checkpoint.rightTokens()).comparison();
    }

    /**
     * Repeats the comparison without the recorded edits of one normalization.
     * @param normalization the normalization whose edits are left out
     * @return the token pairs matched then
     */
    public Set<Correspondence> selectionWithout(Normalization normalization) {
        var leftHistory = historyOf(production.firstSubmission());
        var rightHistory = historyOf(production.secondSubmission());
        // Without any recorded edit, the streams and therefore the matches stay as they are.
        if (!hasEdits(leftHistory, normalization) && !hasEdits(rightHistory, normalization)) {
            return checkpoints.getLast().selection().get();
        }

        var left = leftHistory.tokensWithout(normalization);
        var right = rightHistory.tokensWithout(normalization);
        requireTerminatingToken(left);
        requireTerminatingToken(right);
        return replay(left, right).selection();
    }

    private static boolean hasEdits(NormalizationHistory history, Normalization normalization) {
        return history.steps().stream().anyMatch(step -> step.normalization().equals(normalization) && !step.delta().isEmpty());
    }

    private Replay replay(List<Token> leftTokens, List<Token> rightTokens) {
        var left = production.firstSubmission().copyWithTokens(leftTokens);
        var right = production.secondSubmission().copyWithTokens(rightTokens);
        var mapper = new TokenSequenceMapper(left, right);
        return new Replay(left, new GreedyStringTiling(options, mapper).compare(left, right));
    }

    private static <T> Supplier<T> memoize(Supplier<T> source) {
        var cache = new AtomicReference<T>();
        return () -> cache.updateAndGet(value -> value == null ? source.get() : value);
    }

    // GST may put the shorter snapshot first. Keep the original left snapshot to orient pairs in production order.
    private record Replay(Submission left, JPlagComparison comparison) {
        private Set<Correspondence> selection() {
            return Correspondence.fromComparison(comparison, left);
        }
    }
}
