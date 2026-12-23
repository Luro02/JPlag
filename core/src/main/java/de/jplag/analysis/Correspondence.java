package de.jplag.analysis;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import de.jplag.JPlagComparison;
import de.jplag.Match;
import de.jplag.Submission;
import de.jplag.Token;

/**
 * Identifies a pair of tokens from two submissions. Using token identities allows the same pair to be tracked across
 * normalizations, even when the tokens change type or position.
 * @param leftId the token identity in the left submission
 * @param rightId the token identity in the right submission
 */
public record Correspondence(String leftId, String rightId) {
    /**
     * Extracts the token pairs matched by the comparison. Gaps between the tiles of a merged match are excluded.
     * @param comparison the comparison to extract pairs from
     * @return the matched pairs, with the first submission on the left
     */
    public static Set<Correspondence> fromComparison(JPlagComparison comparison) {
        return fromComparison(comparison, comparison.firstSubmission());
    }

    /**
     * Extracts the matched pairs with a chosen orientation, as the comparison may have swapped its submissions.
     * @param comparison the comparison to extract pairs from
     * @param left the submission of the comparison whose tokens are on the left of each pair
     * @return the matched pairs
     */
    public static Set<Correspondence> fromComparison(JPlagComparison comparison, Submission left) {
        boolean leftFirst = comparison.firstSubmission() == left;
        List<Token> leftTokens = left.getTokenList();
        List<Token> rightTokens = (leftFirst ? comparison.secondSubmission() : comparison.firstSubmission()).getTokenList();

        Set<Correspondence> pairs = new HashSet<>();
        for (Match match : comparison.matches()) {
            for (Match.Tile tile : match.tiles()) {
                int leftStart = leftFirst ? tile.startOfFirst() : tile.startOfSecond();
                int rightStart = leftFirst ? tile.startOfSecond() : tile.startOfFirst();
                for (int offset = 0; offset < tile.length(); offset++) {
                    pairs.add(at(leftTokens, leftStart + offset, rightTokens, rightStart + offset));
                }
            }
        }
        return Set.copyOf(pairs);
    }

    static Correspondence at(List<? extends Token> left, int leftIndex, List<? extends Token> right, int rightIndex) {
        return new Correspondence(left.get(leftIndex).identity(), right.get(rightIndex).identity());
    }
}
