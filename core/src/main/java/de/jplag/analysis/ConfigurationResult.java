package de.jplag.analysis;

import java.nio.file.Path;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import de.jplag.JPlagResult;
import de.jplag.Normalization;
import de.jplag.Submission;
import de.jplag.Token;
import de.jplag.analysis.delta.NormalizationEffects;

public final class ConfigurationResult {
    private final List<Normalization> normalizations;
    private final JPlagResult result;
    private final Map<Path, CapturedStream> streamsBySubmission;

    public ConfigurationResult(Collection<? extends Normalization> normalizations, JPlagResult result) {
        this.normalizations = List.copyOf(normalizations);
        this.result = result;

        Map<Path, CapturedStream> streams = new LinkedHashMap<>();
        for (Submission submission : result.getSubmissions().getSubmissions()) {
            Path root = submission.getRoot().toPath().toAbsolutePath().normalize();
            List<Token> tokens = List.copyOf(submission.getTokenList());
            Map<String, List<String>> transformations = submission.getNormalizationHistory()
                    .map(history -> NormalizationEffects.from(history, tokens)).orElseGet(Map::of);
            streams.put(root, new CapturedStream(tokens, transformations));
        }
        this.streamsBySubmission = Collections.unmodifiableMap(streams);
    }

    public List<Normalization> normalizations() {
        return normalizations;
    }

    public JPlagResult result() {
        return result;
    }

    /**
     * Returns each captured token stream and its recorded transformation names, keyed by normalized submission root.
     * @return the immutable submission lookup
     */
    Map<Path, CapturedStream> streamsBySubmission() {
        return streamsBySubmission;
    }

    record CapturedStream(List<Token> tokens, Map<String, List<String>> transformations) {
    }
}
