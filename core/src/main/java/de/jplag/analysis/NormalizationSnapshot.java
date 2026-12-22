package de.jplag.analysis;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.SequencedMap;

import de.jplag.Normalization;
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
        Map<Path, List<TokenData>> streams = new LinkedHashMap<>();
        for (var submission : submissions.getSubmissions()) {
            Path root = submission.getRoot().toAbsolutePath().normalize();
            streams.put(root, TokenData.capture(submission.getTokenList(), submission.getNormalizationEffects()));
        }
        return new CapturedRun(configuration, streams);
    }

    /**
     * Combines captured configurations into a reportable snapshot.
     * @param runs the captured configurations with the baseline first
     * @return an immutable snapshot of all runs and submissions
     */
    public static NormalizationSnapshot from(List<CapturedRun> runs) {
        List<Configuration> configurations = runs.stream().map(run -> run.configuration).toList();
        Map<Path, Submission> submissions = new LinkedHashMap<>();
        runs.stream().flatMap(run -> run.streams.keySet().stream()).distinct().forEach(root -> submissions.put(root, captureSubmission(root, runs)));
        return new NormalizationSnapshot(configurations, configurations.getFirst().id(), submissions);
    }

    private static Submission captureSubmission(Path root, List<CapturedRun> runs) {
        SequencedMap<String, List<TokenData>> streams = new LinkedHashMap<>();
        for (CapturedRun run : runs) {
            List<TokenData> stream = run.streams.get(root);
            if (stream != null) {
                streams.put(run.configuration.id(), stream);
            }
        }
        return new Submission(streams);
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

    /** A configuration's detached streams, keyed by submission root. */
    public static final class CapturedRun {
        private final Configuration configuration;
        private final Map<Path, List<TokenData>> streams;

        private CapturedRun(Configuration configuration, Map<Path, List<TokenData>> streams) {
            this.configuration = configuration;
            this.streams = Collections.unmodifiableMap(streams);
        }
    }

    /**
     * Captured token streams for a single submission. Tokens with the same identity correspond across configurations, even
     * if their type, position, or source region differs.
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
     * @param identity the identity within the submission, including for file-end tokens
     */
    public record TokenData(String type, SourceRegion region, List<String> transformations, boolean fileEnd, String identity) {
        /**
         * Defensively copies the captured data.
         * @param type token type name (enum constant name or type description)
         * @param region source code span, or {@code null} for {@code FILE_END} or synthetic tokens without a location
         * @param transformations names of transformations that produced or modified this token
         * @param fileEnd {@code true} if this token marks the end of a file
         * @param identity stable occurrence identity for this submission
         */
        public TokenData {
            transformations = List.copyOf(transformations);
        }

        /**
         * @param tokens tokens in stream order, each with a unique, assigned identity
         * @param transformations recorded normalizations by token identity, stored by name
         * @return detached token metadata in stream order
         */
        public static List<TokenData> capture(Collection<? extends Token> tokens, Map<String, List<Normalization>> transformations) {
            var identities = new HashSet<String>();
            List<TokenData> captured = new ArrayList<>(tokens.size());
            for (Token token : tokens) {
                String identity = Objects.requireNonNull(token.identity(), "Missing token identity");
                if (!identities.add(identity)) {
                    throw new IllegalStateException("Duplicate token identity %s at position %d".formatted(identity, captured.size()));
                }
                boolean fileEnd = token.getType() == SharedTokenType.FILE_END;
                SourceRegion region = fileEnd ? null : SourceRegion.from(token).orElse(null);
                String type = token.getType() instanceof Enum<?> value ? value.name() : token.getType().getDescription();
                List<String> names = transformations.getOrDefault(identity, List.of()).stream().map(Normalization::name).toList();
                captured.add(new TokenData(type, region, names, fileEnd, identity));
            }
            return List.copyOf(captured);
        }
    }
}
