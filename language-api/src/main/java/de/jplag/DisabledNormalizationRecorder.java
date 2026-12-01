package de.jplag;

import java.util.List;
import java.util.function.Supplier;

final class DisabledNormalizationRecorder implements NormalizationRecorder {
    /**
     * Shared instance for parses that do not request history.
     */
    static final DisabledNormalizationRecorder INSTANCE = new DisabledNormalizationRecorder();

    private DisabledNormalizationRecorder() {
    }

    @Override
    public void initialize(Supplier<? extends List<? extends Token>> tokenizer) {
    }

    @Override
    public void beginScope(String name, Supplier<? extends List<? extends Token>> tokenizer) {
    }

    @Override
    public void capture(Supplier<? extends List<? extends Token>> tokenizer) {
    }

    @Override
    public void endScope() {
    }
}
