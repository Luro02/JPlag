package de.jplag.analysis.history;

import java.util.List;

import de.jplag.Token;

/**
 * An ordered change or nested scope in a normalization history.
 */
public sealed interface HistoryEntry permits TokenChange, RecordedScope {
    /**
     * Replays the changes recorded in this entry, including any nested scopes.
     * @param tokens the token stream immediately before this entry
     * @return the token stream after all changes in this entry
     */
    List<Token> apply(List<? extends Token> tokens);
}
