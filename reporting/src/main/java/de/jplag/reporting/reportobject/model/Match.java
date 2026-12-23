package de.jplag.reporting.reportobject.model;

import java.util.List;

import de.jplag.Match.Tile;

/**
 * Represents a matched code segment between two files. Stores metadata about the matching code positions in both files.
 * @param firstFileName Name of the first file involved in the match
 * @param secondFileName Name of the second file involved in the match
 * @param startInFirst Start position of the match in the first file
 * @param endInFirst End position of the match in the first file
 * @param startInSecond Start position of the match in the second file
 * @param endInSecond End position of the match in the second file
 * @param lengthOfFirst Length of the matched segment in the first file
 * @param lengthOfSecond Length of the matched segment in the second file
 * @param normalizations names of the normalizations that the chosen attribution method holds responsible for matched
 * token pairs of this match, sorted and without duplicates
 * @param attributionIncomplete whether normalization analysis ran but at least one matched token pair could not be
 * attributed
 * @param tiles exact token subsequences contained in the reported range
 */
public record Match(String firstFileName, String secondFileName, CodePosition startInFirst, CodePosition endInFirst, CodePosition startInSecond,
        CodePosition endInSecond, int lengthOfFirst, int lengthOfSecond, List<String> normalizations, boolean attributionIncomplete,
        List<Tile> tiles) {

    /**
     * Creates a match without transformation metadata.
     * @param firstFileName the first file name
     * @param secondFileName the second file name
     * @param startInFirst the first start position
     * @param endInFirst the first end position
     * @param startInSecond the second start position
     * @param endInSecond the second end position
     * @param lengthOfFirst the first match length
     * @param lengthOfSecond the second match length
     */
    public Match(String firstFileName, String secondFileName, CodePosition startInFirst, CodePosition endInFirst, CodePosition startInSecond,
            CodePosition endInSecond, int lengthOfFirst, int lengthOfSecond) {
        this(firstFileName, secondFileName, startInFirst, endInFirst, startInSecond, endInSecond, lengthOfFirst, lengthOfSecond, List.of(), false,
                List.of());
    }
}
