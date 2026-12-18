package de.jplag.analysis.history;

import java.util.List;

import de.jplag.Token;
import de.jplag.analysis.delta.Delta;

/**
 * An edit between successive observations.
 * @param delta edits that reproduce the observed change
 */
public record TokenChange(Delta<Token> delta) implements HistoryEntry {

    @Override
    public List<Token> apply(List<? extends Token> tokens) {
        return this.delta.apply(tokens);
    }
}
