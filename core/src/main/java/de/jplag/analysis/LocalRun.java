package de.jplag.analysis;

/**
 * A maximal sequence of consecutive token pairs with matching types in both submissions. A run can exist even if it is
 * too short to form a match.
 * @param start the first pair in the run
 * @param end the last pair in the run, inclusive
 * @param length the number of token pairs in the run
 */
public record LocalRun(Correspondence start, Correspondence end, int length) {
}
