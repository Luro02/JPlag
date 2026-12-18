package de.jplag.analysis;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import de.jplag.Match;
import de.jplag.Token;
import de.jplag.TokenType;

/**
 * Determines how far two token streams agree around a given pair of tokens, independently of which matches the
 * comparison algorithm selects.
 * @param left the token stream of the left submission
 * @param right the token stream of the right submission
 */
public record LocalRunAnalysis(List<? extends Token> left, List<? extends Token> right) {
    /**
     * Finds the longest contiguous run of matching token types containing each requested pair.
     * @param targets the token pairs to examine
     * @return each pair mapped to its run, omitting pairs where either token is absent, excluded from matching or has a
     * different type from its counterpart
     */
    public Map<Correspondence, LocalRun> analyze(Set<Correspondence> targets) {
        if (targets.isEmpty()) {
            return Map.of();
        }

        var leftPositions = positions(left);
        var rightPositions = positions(right);
        Map<Correspondence, LocalRun> runs = HashMap.newHashMap(targets.size());

        for (Correspondence target : targets) {
            if (runs.containsKey(target)) {
                continue;
            }

            Integer leftIndex = leftPositions.get(target.leftId());
            Integer rightIndex = rightPositions.get(target.rightId());
            if (leftIndex == null || rightIndex == null || !matchesAt(leftIndex, rightIndex)) {
                continue;
            }

            Match.Tile tile = findRun(leftIndex, rightIndex);
            var first = correspondenceAt(tile, 0);
            var last = correspondenceAt(tile, tile.length() - 1);
            var run = new LocalRun(first, last, tile.length());

            // All target pairs within this tile share the same maximal run.
            for (int offset = 0; offset < tile.length(); offset++) {
                var member = correspondenceAt(tile, offset);
                if (targets.contains(member)) {
                    runs.put(member, run);
                }
            }
        }

        return Map.copyOf(runs);
    }

    private Correspondence correspondenceAt(Match.Tile tile, int offset) {
        return Correspondence.at(left, tile.startOfFirst() + offset, right, tile.startOfSecond() + offset);
    }

    private Match.Tile findRun(int leftIndex, int rightIndex) {
        int length = 1;
        int leftAt = leftIndex;
        int rightAt = rightIndex;

        while (matchesAt(leftAt - 1, rightAt - 1)) {
            leftAt -= 1;
            rightAt -= 1;
            length += 1;
        }

        while (matchesAt(leftAt + length, rightAt + length)) {
            length += 1;
        }

        return new Match.Tile(leftAt, rightAt, length);
    }

    private boolean matchesAt(int leftIndex, int rightIndex) {
        if (leftIndex < 0 || rightIndex < 0 || leftIndex >= left.size() || rightIndex >= right.size()) {
            return false;
        }

        TokenType leftType = left.get(leftIndex).getType();
        TokenType rightType = right.get(rightIndex).getType();

        return leftType.equals(rightType) && !leftType.isExcludedFromMatching() && !rightType.isExcludedFromMatching();
    }

    private static Map<String, Integer> positions(Collection<? extends Token> tokens) {
        Map<String, Integer> positions = HashMap.newHashMap(tokens.size());
        int index = 0;
        for (Token token : tokens) {
            positions.put(token.identity(), index++);
        }
        return positions;
    }
}
