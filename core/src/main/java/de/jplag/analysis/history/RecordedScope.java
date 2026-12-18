package de.jplag.analysis.history;

import java.util.List;

import de.jplag.Token;

/**
 * History observed while one normalization was active.
 * @param name the normalization name
 * @param entries the changes and nested scopes in observation order
 */
public record RecordedScope(String name, List<HistoryEntry> entries) implements HistoryEntry {
    /**
     * Captures the entries when the scope closes.
     * @param name the normalization name
     * @param entries the completed entries in observation order
     */
    public RecordedScope {
        entries = List.copyOf(entries);
    }

    @Override
    public List<Token> apply(List<? extends Token> tokens) {
        List<Token> result = List.copyOf(tokens);
        for (var entry : this.entries) {
            result = entry.apply(result);
        }

        return result;
    }
}
