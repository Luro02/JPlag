package de.jplag;

import java.util.List;
import java.util.function.Supplier;

/**
 * Records how a language's token stream changes during one parse: the stream before any optional normalization, then
 * the changes made by each normalization in turn. Snapshot suppliers are evaluated during the call and are never
 * retained.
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
     * Records everything that changed since the preceding snapshot as the effect of one normalization. Call once for each
     * normalization that runs, after all of its changes, even if it changed nothing.
     * @param normalization the normalization that has just run
     * @param tokenizer produces the token stream after the normalization
     */
    void record(Normalization normalization, Supplier<? extends List<? extends Token>> tokenizer);
}
