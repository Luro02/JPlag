package de.jplag;

import java.util.List;

/**
 * Represents two code fragments in two submissions that are structurally similar. These sections are usually identical
 * token subsequences, but can vary slightly when employing post-processing mechanisms, for example subsequence match
 * merging.
 * @param startOfFirst is the index of the first token of the match in the first submission.
 * @param startOfSecond is the index of the first token of the match in the second submission.
 * @param lengthOfFirst is the length of these similar sections (number of tokens) in the first submission.
 * @param lengthOfSecond is the length of these similar sections (number of tokens) in the second submission.
 * @param tiles exact matched subsequences inside the outer range. A merged range can contain gaps between these
 * subsequences. An empty list means no exact subsequences were recorded.
 */
public record Match(int startOfFirst, int startOfSecond, int lengthOfFirst, int lengthOfSecond, List<Tile> tiles) {

    /**
     * Captures the exact tiles independently of the caller.
     * @param startOfFirst first submission start index
     * @param startOfSecond second submission start index
     * @param lengthOfFirst length of the first outer range
     * @param lengthOfSecond length of the second outer range
     * @param tiles exact subsequences contained in the outer ranges
     */
    public Match {
        tiles = List.copyOf(tiles);
    }

    /**
     * Creates a range without information about its exact matches.
     * @param startOfFirst zero-based start of the outer range in the first submission
     * @param startOfSecond zero-based start of the outer range in the second submission
     * @param lengthOfFirst number of tokens in the first range
     * @param lengthOfSecond number of tokens in the second range
     */
    public Match(int startOfFirst, int startOfSecond, int lengthOfFirst, int lengthOfSecond) {
        this(startOfFirst, startOfSecond, lengthOfFirst, lengthOfSecond, List.of());
    }

    /**
     * A pair of exact subsequences. Tokens at the same offset from the two starts match each other.
     * @param startOfFirst zero-based start in the first submission
     * @param startOfSecond zero-based start in the second submission
     * @param length number of corresponding tokens
     */
    public record Tile(int startOfFirst, int startOfSecond, int length) {
    }

    /**
     * Checks if two matches overlap.
     * @param other the match that is compared against the given.
     * @return true if they do.
     */
    public boolean overlaps(Match other) {
        if (startOfFirst < other.startOfFirst) {
            if (other.startOfFirst - startOfFirst < lengthOfFirst) {
                return true;
            }
        } else if (startOfFirst - other.startOfFirst < other.lengthOfFirst) {
            return true;
        }

        if (startOfSecond < other.startOfSecond) {
            return other.startOfSecond - startOfSecond < lengthOfSecond;
        }
        return startOfSecond - other.startOfSecond < other.lengthOfSecond;
    }

    /**
     * @return the token index of the last token of the match in the first submission.
     */
    public int endOfFirst() {
        return startOfFirst + lengthOfFirst - 1;
    }

    /**
     * @return the token index of the last token of the match in the second submission.
     */
    public int endOfSecond() {
        return startOfSecond + lengthOfSecond - 1;
    }

    /**
     * @return the minimal length of the match, which is the minimum of both sides of the match. For many matches, both
     * sides have the same length.
     */
    public int minimumLength() {
        return Math.min(lengthOfFirst, lengthOfSecond);
    }

    /**
     * @return length is the length of these similar sections (number of tokens).
     * @see Match#minimumLength()
     * @deprecated matches are no longer required to be symmetrical. Thus, both sides can have different lengths. This
     * method now returns the minimal length.
     */
    @Deprecated(since = "6.2.0", forRemoval = true)
    public int length() {
        return minimumLength();
    }
}
