package de.jplag;

import java.util.List;
import java.util.function.Supplier;

/**
 * Records how a language's token stream changes during one parse. Named scopes can contain both token changes and
 * nested scopes, for example one nested scope per application of a normalization. Snapshot suppliers are evaluated
 * during the call and are never retained.
 */
public interface NormalizationRecorder {
    /** A recorder that ignores all calls without evaluating snapshot suppliers. */
    NormalizationRecorder DISABLED = DisabledNormalizationRecorder.INSTANCE;

    /**
     * Captures the first usable token stream, before optional normalizations. Call once before recording changes.
     * @param tokenizer produces the current stream in the language's token order
     */
    void initialize(Supplier<? extends List<? extends Token>> tokenizer);

    /**
     * Opens a named scope. Any change since the preceding snapshot is recorded before the scope opens, in its enclosing
     * scope or at the top level.
     * @param name describes the normalization or application whose changes will be grouped
     * @param tokenizer produces the token stream immediately before the scope's work
     */
    void beginScope(String name, Supplier<? extends List<? extends Token>> tokenizer);

    /**
     * Records changes since the preceding snapshot, in the innermost open scope or at the top level.
     * @param tokenizer produces the token stream after the change being recorded
     */
    void capture(Supplier<? extends List<? extends Token>> tokenizer);

    /**
     * Closes the innermost open scope. Capture any final changes belonging to that scope before closing it.
     */
    void endScope();
}
