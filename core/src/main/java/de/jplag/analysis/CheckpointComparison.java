package de.jplag.analysis;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import de.jplag.JPlagComparison;
import de.jplag.Normalization;
import de.jplag.Submission;
import de.jplag.Token;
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
    private final List<AlignedCheckpoint> checkpoints;
    private final Map<Integer, Set<Correspondence>> selections;
    private final Map<Integer, Map<Correspondence, LocalRun>> localRuns;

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
        this.selections = new HashMap<>();
        this.localRuns = new HashMap<>();

        var left = checkpointsFor(production.firstSubmission());
        var right = checkpointsFor(production.secondSubmission());

        if (left.size() != right.size()) {
            throw new IllegalArgumentException("Normalization histories have different normalization counts");
        }
        checkpoints = new ArrayList<>(left.size());
        for (int index = 0; index < left.size(); index++) {
            var first = left.get(index);
            var second = right.get(index);
            if (!Objects.equals(first.normalization(), second.normalization())) {
                throw new IllegalArgumentException("Normalization histories have different normalizations");
            }
            checkpoints.add(new AlignedCheckpoint(first.normalization(), first.tokens(), second.tokens()));
        }
    }

    // TODO: The unpacking of history from submission then repacking feels redundant

    private static List<Checkpoint> checkpointsFor(Submission submission) {
        var history = submission.getNormalizationHistory()
                .orElseThrow(() -> new IllegalArgumentException("Normalization History is required for checkpoint comparison"));
        var checkpoints = history.checkpoints();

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

        // GST stops extending a match at an excluded token without checking the array bounds.
        for (Checkpoint checkpoint : checkpoints) {
            var tokens = checkpoint.tokens();
            if (tokens.isEmpty() || !tokens.getLast().getType().isExcludedFromMatching()) {
                throw new IllegalArgumentException("Checkpoint lacks a terminating excluded token");
            }
        }

        return checkpoints;
    }

    /**
     * @return the number of recorded normalizations, excluding the baseline
     */
    public int normalizationCount() {
        return checkpoints.size() - 1;
    }

    /**
     * Tracks which token pairs are matched at each checkpoint and how the local runs containing the final comparison's
     * matched pairs change.
     * @return one observation for the baseline and each subsequent normalization, in execution order
     */
    public List<MatchingObservation> analyze() {
        List<MatchingObservation> observations = new ArrayList<>(checkpoints.size());

        for (int index = 0; index < checkpoints.size(); index++) {
            observations.add(new MatchingObservation(normalizationAt(index), selectionAt(index), localRunsAt(index)));
        }

        return List.copyOf(observations);
    }

    // TODO: reconsider these helper methods later

    /**
     * @param completedNormalizations the checkpoint, as in {@link #compareAt(int)}
     * @return the normalization that ran last before the checkpoint, or null for the baseline
     */
    public Normalization normalizationAt(int completedNormalizations) {
        return checkpoints.get(completedNormalizations).normalization();
    }

    /**
     * Returns the token pairs matched at a checkpoint. The final checkpoint's pairs are those of the original comparison.
     * @param completedNormalizations the checkpoint, as in {@link #compareAt(int)}
     * @return all matched pairs, with the original comparison's first submission on the left
     */
    public Set<Correspondence> selectionAt(int completedNormalizations) {
        // The final selection always comes from production, even when the last normalization made no edits.
        if (completedNormalizations == normalizationCount()) {
            return selections.computeIfAbsent(completedNormalizations, _ -> Correspondence.fromComparison(production));
        }

        return selections.computeIfAbsent(firstWithSameStreams(completedNormalizations), index -> replay(checkpoints.get(index)).selection());
    }

    /**
     * Returns the local runs that pairs matched by the original comparison are part of at a checkpoint.
     * @param completedNormalizations the checkpoint, as in {@link #compareAt(int)}
     * @return each pair mapped to its run, omitting pairs that have no run at this checkpoint, see
     * {@link LocalRunAnalysis#analyze(Set)}
     */
    public Map<Correspondence, LocalRun> localRunsAt(int completedNormalizations) {
        return localRuns.computeIfAbsent(firstWithSameStreams(completedNormalizations), index -> {
            var checkpoint = checkpoints.get(index);
            return new LocalRunAnalysis(checkpoint.left(), checkpoint.right()).analyze(selectionAt(normalizationCount()));
        });
    }

    /**
     * @param completedNormalizations the checkpoint, as in {@link #compareAt(int)}
     * @return the left submission's immutable token stream at the checkpoint
     */
    public List<Token> leftTokensAt(int completedNormalizations) {
        return checkpoints.get(completedNormalizations).left();
    }

    /**
     * @param completedNormalizations the checkpoint, as in {@link #compareAt(int)}
     * @return the right submission's immutable token stream at the checkpoint
     */
    public List<Token> rightTokensAt(int completedNormalizations) {
        return checkpoints.get(completedNormalizations).right();
    }

    // Checkpoints with unchanged streams share the cached evidence of the earliest of them.
    private int firstWithSameStreams(int index) {
        int position = index;

        while (position > 0 && checkpoints.get(position).unchangedFrom(checkpoints.get(position - 1))) {
            position -= 1;
        }
        return position;
    }

    /**
     * Repeats the comparison using the token streams at the specified checkpoint.
     * @param completedNormalizations the number of normalizations applied, from zero for the baseline to
     * {@link #normalizationCount()} for the final checkpoint
     * @return the comparison at that checkpoint
     * @throws IndexOutOfBoundsException if the checkpoint does not exist
     */
    public JPlagComparison compareAt(int completedNormalizations) {
        return replay(checkpoints.get(completedNormalizations)).comparison();
    }

    private Replay replay(AlignedCheckpoint checkpoint) {
        var left = production.firstSubmission().copyWithTokens(checkpoint.left());
        var right = production.secondSubmission().copyWithTokens(checkpoint.right());
        var mapper = new TokenSequenceMapper(left, right);
        return new Replay(left, new GreedyStringTiling(options, mapper).compare(left, right));
    }

    private record AlignedCheckpoint(Normalization normalization, List<Token> left, List<Token> right) {
        private boolean unchangedFrom(AlignedCheckpoint previous) {
            // Equal token types can hide reordered identities. Replay shares the
            // same immutable list when a normalization made no edits.
            return left == previous.left && right == previous.right;
        }
    }

    // GST may put the shorter snapshot first. Keep the original left snapshot to orient pairs in production order.
    private record Replay(Submission left, JPlagComparison comparison) {
        private Set<Correspondence> selection() {
            return Correspondence.fromComparison(comparison, left);
        }
    }
}
