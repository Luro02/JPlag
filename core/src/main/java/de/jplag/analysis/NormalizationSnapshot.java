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
import java.util.stream.IntStream;

import de.jplag.Normalization;
import de.jplag.SharedTokenType;
import de.jplag.Token;
import de.jplag.analysis.ConfigurationResult.CapturedStream;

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
     * Builds a detached snapshot from a completed normalization analysis.
     * @param analysis the completed analysis result (must contain at least the baseline run)
     * @return an immutable snapshot of all runs and submissions
     */
    public static NormalizationSnapshot from(NormalizationAnalysis.Result analysis) {
        List<ConfigurationResult> rawRuns = analysis.runs();
        List<IndexedRun> runs = IntStream.range(0, rawRuns.size())
                .mapToObj(index -> IndexedRun.from(index, rawRuns.get(index), analysis.reportingRun())).toList();
        List<Configuration> configurations = runs.stream().map(IndexedRun::config).toList();
        String baselineId = configurations.getFirst().id();

        Map<Path, Submission> submissions = new LinkedHashMap<>();
        rawRuns.stream().flatMap(run -> run.streamsBySubmission().keySet().stream()).distinct()
                .forEach(root -> submissions.put(root, captureSubmission(root, runs, analysis.reportingRun())));
        return new NormalizationSnapshot(configurations, baselineId, submissions);
    }

    private static Submission captureSubmission(Path root, List<IndexedRun> runs, ConfigurationResult reportingRun) {
        List<Stream> streams = new ArrayList<>();
        // One lookup across all configurations also covers tokens absent from the baseline.
        Map<String, Integer> keys = new HashMap<>();
        // The core report assigns keys in reporting-stream order as well.
        CapturedStream reporting = reportingRun.streamsBySubmission().get(root);
        if (reporting != null) {
            for (Token token : reporting.tokens()) {
                keys.computeIfAbsent(Objects.requireNonNull(token.identity(), "Missing token identity"), _ -> keys.size());
            }
        }
        for (IndexedRun entry : runs) {
            CapturedStream stream = entry.run().streamsBySubmission().get(root);
            if (stream != null) {
                streams.add(captureStream(entry.config().id(), stream, keys));
            }
        }
        return new Submission(streams);
    }

    private static Stream captureStream(String configurationId, CapturedStream stream, Map<String, Integer> keys) {
        Collection<String> identities = new HashSet<>();
        List<TokenData> captured = new ArrayList<>();

        for (Token token : stream.tokens()) {
            boolean fileEnd = token.getType() == SharedTokenType.FILE_END;
            SourceRegion region = fileEnd ? null : SourceRegion.from(token).orElse(null);
            String key = Objects.requireNonNull(token.identity(), "Missing token identity");
            if (!identities.add(key)) {
                throw new IllegalStateException("Duplicate token identity %s in %s at position %d".formatted(key, configurationId, captured.size()));
            }
            int correspondenceKey = keys.computeIfAbsent(key, _ -> keys.size());

            String type = token.getType() instanceof Enum<?> enumType ? enumType.name() : token.getType().getDescription();
            List<String> transformations = stream.transformations().getOrDefault(key, List.of());
            captured.add(new TokenData(type, region, transformations, fileEnd, correspondenceKey));
        }
        return new Stream(configurationId, captured);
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

    private record IndexedRun(Configuration config, ConfigurationResult run) {
        private static IndexedRun from(int index, ConfigurationResult run, ConfigurationResult reportingRun) {
            String name = "Configuration " + index;
            if (index == 0) {
                name = "Baseline";
            } else if (run == reportingRun) {
                name = "Fully normalized";
            }

            List<String> normalizationNames = run.normalizations().stream().map(Normalization::name).toList();
            var config = new Configuration("configuration-" + index, name, normalizationNames, run.result().getOptions().normalize());

            return new IndexedRun(config, run);
        }
    }

    /**
     * Captured token streams for a single submission. Tokens with the same non-null correspondence key belong together
     * across configurations, even when their type, position, or source region differs. Keys have no meaning outside this
     * submission's snapshot.
     * @param streams token streams for each configuration that processed this submission
     */
    public record Submission(List<Stream> streams) {
        /**
         * Defensively copies the captured data.
         * @param streams token streams for each configuration that processed this submission
         */
        public Submission {
            streams = List.copyOf(streams);
        }
    }

    /**
     * Captured token sequence for one submission under one configuration.
     * @param configurationId ID of the configuration that produced this stream
     * @param tokens captured tokens in stream index order, including trailing {@code FILE_END} markers
     */
    public record Stream(String configurationId, List<TokenData> tokens) {
        /**
         * Defensively copies the captured data.
         * @param configurationId ID of the configuration that produced this stream
         * @param tokens captured tokens in stream index order, including trailing {@code FILE_END} markers
         */
        public Stream {
            tokens = List.copyOf(tokens);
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
