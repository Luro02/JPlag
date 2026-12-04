package de.jplag.analysis;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.SequencedMap;

import de.jplag.SharedTokenType;
import de.jplag.SubmissionSet;
import de.jplag.Token;

/**
 * An immutable, self-contained snapshot of a normalization analysis run.
 * <p>
 * Copies token metadata into plain value objects so the snapshot can be serialized or inspected without holding
 * references to mutable parser, AST, or comparison objects.
 * @param configurations the normalization configurations evaluated, with the baseline first
 * @param baselineConfigurationId the ID of the baseline configuration
 * @param submissions captured token streams, keyed by normalized submission root path
 */
public record NormalizationSnapshot(List<Configuration> configurations, String baselineConfigurationId, Map<Path, Submission> submissions) {
    /**
     * Defensively copies the captured data.
     * @param configurations the normalization configurations evaluated, with the baseline first
     * @param baselineConfigurationId the ID of the baseline configuration
     * @param submissions captured token streams, keyed by normalized submission root path
     */
    public NormalizationSnapshot {
        configurations = List.copyOf(configurations);
        submissions = Collections.unmodifiableMap(new LinkedHashMap<>(submissions));
    }

    /**
     * Captures a prepared configuration while its submissions still hold the streams for that run.
     * @param configuration metadata describing the run
     * @param submissions prepared submissions for this configuration
     * @return the token streams and attributed transformation names for the configuration
     */
    public static CapturedRun capture(Configuration configuration, SubmissionSet submissions) {
        Map<Path, CapturedStream> streams = new LinkedHashMap<>();
        for (var submission : submissions.getSubmissions()) {
            Path root = submission.getRoot().toAbsolutePath().normalize();
            streams.put(root, new CapturedStream(List.copyOf(submission.getTokenList()), submission.getNormalizationEffects()));
        }
        return new CapturedRun(configuration, streams);
    }

    /**
     * Combines captured configurations into a reportable snapshot.
     * @param runs the captured configurations with the baseline first
     * @param reportingRun the configuration that produced the report's comparisons
     * @return an immutable snapshot of all runs and submissions
     */
    public static NormalizationSnapshot from(List<CapturedRun> runs, CapturedRun reportingRun) {
        List<Configuration> configurations = runs.stream().map(run -> run.configuration).toList();
        Map<Path, Submission> submissions = new LinkedHashMap<>();
        runs.stream().flatMap(run -> run.streams.keySet().stream()).distinct()
                .forEach(root -> submissions.put(root, captureSubmission(root, runs, reportingRun)));
        return new NormalizationSnapshot(configurations, configurations.getFirst().id(), submissions);
    }

    private static Submission captureSubmission(Path root, List<CapturedRun> runs, CapturedRun reportingRun) {
        SequencedMap<String, List<TokenData>> streams = new LinkedHashMap<>();
        Map<String, Integer> keys = new HashMap<>();
        // The core report assigns keys in reporting-stream order as well.
        CapturedStream reporting = reportingRun.streams.get(root);
        if (reporting != null) {
            for (Token token : reporting.tokens()) {
                keys.computeIfAbsent(Objects.requireNonNull(token.identity(), "Missing token identity"), _ -> keys.size());
            }
        }
        for (CapturedRun run : runs) {
            CapturedStream stream = run.streams.get(root);
            if (stream != null) {
                streams.put(run.configuration.id(), captureStream(run.configuration.id(), stream, keys));
            }
        }
        return new Submission(streams);
    }

    private static List<TokenData> captureStream(String configurationId, CapturedStream stream, Map<String, Integer> keys) {
        Collection<String> identities = new HashSet<>();
        List<TokenData> captured = new ArrayList<>(stream.tokens().size());
        for (Token token : stream.tokens()) {
            String identity = Objects.requireNonNull(token.identity(), "Missing token identity");
            if (!identities.add(identity)) {
                throw new IllegalStateException(
                        "Duplicate token identity %s in %s at position %d".formatted(identity, configurationId, captured.size()));
            }
            int key = keys.computeIfAbsent(identity, _ -> keys.size());
            boolean fileEnd = token.getType() == SharedTokenType.FILE_END;
            SourceRegion region = fileEnd ? null : SourceRegion.from(token).orElse(null);
            String type = token.getType() instanceof Enum<?> value ? value.name() : token.getType().getDescription();
            var transformations = stream.transformations().getOrDefault(identity, List.of());
            captured.add(new TokenData(type, region, transformations, fileEnd, key));
        }
        return captured;
    }

    /**
     * Metadata describing a single normalization configuration run.
     * @param id unique configuration identifier (e.g., {@code "configuration-0"})
     * @param name human-readable label (e.g., {@code "Baseline"}, {@code "Fully normalized"})
     * @param normalizations names of the active normalizations in execution order
     * @param normalize whether normalization was enabled for this run
     */
    public record Configuration(String id, String name, List<String> normalizations, boolean normalize) {
        /**
         * Defensively copies the captured data.
         * @param id unique configuration identifier (e.g., {@code "configuration-0"})
         * @param name human-readable label (e.g., {@code "Baseline"}, {@code "Fully normalized"})
         * @param normalizations names of the active normalizations in execution order
         * @param normalize whether normalization was enabled for this run
         */
        public Configuration {
            normalizations = List.copyOf(normalizations);
        }
    }

    /** A configuration's captured streams, before correspondence keys have been assigned across runs. */
    public static final class CapturedRun {
        private final Configuration configuration;
        private final Map<Path, CapturedStream> streams;

        private CapturedRun(Configuration configuration, Map<Path, CapturedStream> streams) {
            this.configuration = configuration;
            this.streams = Collections.unmodifiableMap(streams);
        }
    }

    private record CapturedStream(List<Token> tokens, Map<String, List<String>> transformations) {
    }

    /**
     * Captured token streams for a single submission. Tokens with the same non-null correspondence key belong together
     * across configurations, even when their type, position, or source region differs. Keys have no meaning outside this
     * submission's snapshot.
     * @param streams ordered token streams keyed by the configurations that processed this submission
     */
    public record Submission(SequencedMap<String, List<TokenData>> streams) {
        /**
         * Copies each stream while preserving configuration order.
         * @param streams token streams keyed by configuration
         */
        public Submission {
            var copy = new LinkedHashMap<>(streams);
            copy.replaceAll((_, tokens) -> List.copyOf(tokens));
            streams = Collections.unmodifiableSequencedMap(copy);
        }
    }

    /**
     * Detached metadata for a single token.
     * @param type token type name (enum constant name or type description)
     * @param region source code span, or {@code null} for {@code FILE_END} or synthetic tokens without a location
     * @param transformations names of recorded normalizations that added or changed this token
     * @param fileEnd {@code true} if this token marks the end of a file
     * @param correspondenceKey opaque key shared by corresponding token occurrences across configurations of this
     * submission, derived from {@link Token#identity()}, including file-end tokens.
     */
    public record TokenData(String type, SourceRegion region, List<String> transformations, boolean fileEnd, int correspondenceKey) {
        /**
         * Defensively copies the captured data.
         * @param type token type name (enum constant name or type description)
         * @param region source code span, or {@code null} for {@code FILE_END} or synthetic tokens without a location
         * @param transformations names of transformations that produced or modified this token
         * @param fileEnd {@code true} if this token marks the end of a file
         * @param correspondenceKey opaque key shared by corresponding tokens in this submission, including file-end tokens
         */
        public TokenData {
            transformations = List.copyOf(transformations);
        }
    }
}
