package de.jplag.analysis.attribution;

import static de.jplag.SharedTokenType.FILE_END;
import static de.jplag.analysis.attribution.RecordedRunAttributionTest.token;
import static de.jplag.java.JavaTokenType.J_ASSIGN;
import static de.jplag.java.JavaTokenType.J_BREAK;
import static de.jplag.java.JavaTokenType.J_CONTINUE;
import static de.jplag.java.JavaTokenType.J_RETURN;
import static de.jplag.java.JavaTokenType.J_THROW;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.stream.Collectors;

import de.jplag.JPlagComparison;
import de.jplag.NormalizableLanguage;
import de.jplag.Normalization;
import de.jplag.NormalizationRecorder;
import de.jplag.ParsingException;
import de.jplag.Submission;
import de.jplag.SubmissionSet;
import de.jplag.Token;
import de.jplag.TokenType;
import de.jplag.analysis.Correspondence;
import de.jplag.analysis.NormalizationAnalysisOptions;
import de.jplag.comparison.GreedyStringTiling;
import de.jplag.comparison.TokenSequenceMapper;
import de.jplag.exceptions.ExitException;
import de.jplag.java.JavaLanguage;
import de.jplag.options.JPlagOptions;

/**
 * A run over submissions whose sources are strings with one token per character.
 */
final class SymbolRun {
    /** Removes the X characters. */
    static final Normalization X = new Removal('X');
    /** Removes the Y characters. */
    static final Normalization Y = new Removal('Y');
    /** Removes the X characters like {@link #X}, so that either one alone can complete a match. */
    static final Normalization ALIAS_X = new Alias('X');
    private static final Map<Character, TokenType> TYPES = Map.of('A', J_ASSIGN, 'B', J_RETURN, 'C', J_BREAK, 'X', J_CONTINUE, 'Y', J_THROW);

    private final Map<String, String> sources;
    /** The names of the parsed submissions, one entry per parse. */
    final List<String> parsed;
    /** The options of the run, to be changed before the first comparison. */
    JPlagOptions options;
    /** Lets a later parse of a submission yield no tokens. */
    BiPredicate<String, List<Normalization>> yieldsNoTokens;
    /** Lets a later parse of a submission fail. */
    ParseCheck parseCheck;
    /** The normalizations of the run, to be changed before the first comparison. */
    List<Normalization> normalizations;
    private Map<String, Submission> submissions;

    SymbolRun(Map<String, String> sources) {
        this.sources = sources;
        // Submissions are parsed in parallel.
        this.parsed = Collections.synchronizedList(new ArrayList<>());
        this.options = new JPlagOptions(new JavaLanguage(), Set.of(), Set.of()).withMinimumTokenMatch(3);
        this.normalizations = List.of(X, Y);
        this.yieldsNoTokens = (_, _) -> false;
        this.parseCheck = (_, _) -> {
        };
    }

    // Identifies tokens by their submission and their position in the source.
    static Correspondence pair(String left, int leftIndex, String right, int rightIndex) {
        return new Correspondence(left + leftIndex, right + rightIndex);
    }

    JPlagComparison compare(String left, String right) throws ExitException {
        if (submissions == null) {
            var language = new SymbolLanguage(this, normalizations);
            var recorded = sources.keySet().stream().map(name -> new Submission(name, Path.of(name), true, List.of(Path.of(name)), language))
                    .toList();
            new SubmissionSet(recorded, null,
                    options.withLanguage(language).withNormalizationAnalysisOptions(new NormalizationAnalysisOptions(true)));
            submissions = recorded.stream().collect(Collectors.toMap(Submission::getName, submission -> submission));
        }

        var first = submissions.get(left);
        var second = submissions.get(right);
        return new GreedyStringTiling(options, new TokenSequenceMapper(first, second)).compare(first, second);
    }

    List<MatchingTrace> traces(JPlagComparison... comparisons) {
        var language = new SymbolLanguage(this, normalizations);
        var configurations = new ConfigurationComparisons(language, options.withLanguage(language), normalizations, Arrays.asList(comparisons));
        return Arrays.stream(comparisons).map(configurations::trace).toList();
    }

    private record Removal(char symbol) implements Normalization {
        @Override
        public String name() {
            return "remove " + symbol;
        }
    }

    // Not equal to Removal, so that both can be enabled at once.
    private record Alias(char symbol) implements Normalization {
        @Override
        public String name() {
            return "alias of remove " + symbol;
        }
    }

    interface ParseCheck {
        void check(String name, List<Normalization> enabled) throws ParsingException;
    }

    private record SymbolLanguage(SymbolRun run, List<Normalization> enabled) implements NormalizableLanguage {
        @Override
        public List<Token> parse(Set<Path> files, boolean normalize, NormalizationRecorder recorder) throws ParsingException {
            String name = files.iterator().next().toString();
            run.parsed.add(name);
            run.parseCheck.check(name, enabled);
            if (run.yieldsNoTokens.test(name, enabled)) {
                return List.of();
            }

            List<Normalization> applied = new ArrayList<>();
            recorder.initialize(() -> tokens(name, applied));
            for (Normalization normalization : enabled) {
                applied.add(normalization);
                recorder.record(normalization, () -> tokens(name, applied));
            }
            return tokens(name, applied);
        }

        private static boolean removes(List<Normalization> applied, char symbol) {
            return applied.contains(new Removal(symbol)) || applied.contains(new Alias(symbol));
        }

        private List<Token> tokens(String name, List<Normalization> applied) {
            String source = run.sources.get(name);
            List<Token> tokens = new ArrayList<>();
            for (int index = 0; index < source.length(); index++) {
                if (!removes(applied, source.charAt(index))) {
                    tokens.add(token(name + index, TYPES.get(source.charAt(index))));
                }
            }
            tokens.add(token(name + "end", FILE_END));
            return tokens;
        }

        @Override
        public List<Token> parse(Set<Path> files, boolean normalize) throws ParsingException {
            return parse(files, normalize, NormalizationRecorder.DISABLED);
        }

        @Override
        public List<Normalization> availableNormalizations() {
            return List.of(X, Y);
        }

        @Override
        public NormalizableLanguage withNormalizations(List<? extends Normalization> normalizations) {
            return new SymbolLanguage(run, List.copyOf(normalizations));
        }

        @Override
        public List<String> fileExtensions() {
            return List.of();
        }

        @Override
        public String getName() {
            return "symbols";
        }

        @Override
        public String getIdentifier() {
            return "symbols";
        }

        @Override
        public int minimumTokenMatch() {
            return 3;
        }

        @Override
        public String getVersionFlagInformation() {
            return "symbols";
        }

        @Override
        public boolean requiresCoreNormalization() {
            return false;
        }
    }
}
