package de.jplag;

import static org.junit.jupiter.api.Assertions.assertIterableEquals;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import de.jplag.analysis.NormalizationAnalysisOptions;
import de.jplag.exceptions.ExitException;
import de.jplag.java.JavaLanguage;
import de.jplag.options.JPlagOptions;

class NormalizationTest extends TestBase {
    private final Map<String, List<TokenType>> tokenStringMap;
    private final List<TokenType> originalTokenString;

    NormalizationTest() throws ExitException {
        JPlagOptions options = getDefaultOptions("normalization");
        SubmissionSetBuilder builder = new SubmissionSetBuilder(options);
        SubmissionSet submissionSet = builder.buildSubmissionSet();
        submissionSet.normalizeSubmissions();
        Function<Submission, List<TokenType>> getTokenString = submission -> submission.getTokenList().stream().map(Token::getType).toList();
        tokenStringMap = submissionSet.getSubmissions().stream().collect(Collectors.toMap(Submission::getName, getTokenString));
        originalTokenString = tokenStringMap.get("Squares.java");
    }

    @Test
    void normalizationAnalysisRecordsBothConfigurationsAndReturnsEnabledResult() throws ExitException, ParsingException {
        var language = mock(NormalizableLanguage.class, delegatesTo(new JavaLanguage()));
        var disabledLanguage = mock(NormalizableLanguage.class, delegatesTo(new JavaLanguage()));
        var enabledLanguage = mock(NormalizableLanguage.class, delegatesTo(new JavaLanguage()));
        List<Normalization> normalizations = List.of(() -> "normalization");
        doReturn(normalizations).when(language).availableNormalizations();
        doReturn(disabledLanguage).when(language).withNormalizations(List.of());
        doReturn(enabledLanguage).when(language).withNormalizations(normalizations);
        var parser = new JavaLanguage();
        for (var configuredLanguage : List.of(disabledLanguage, enabledLanguage)) {
            doReturn(false).when(configuredLanguage).requiresCoreNormalization();
            doAnswer(invocation -> {
                List<Token> tokens = parser.parse(invocation.getArgument(0), invocation.getArgument(1));
                for (int i = 0; i < tokens.size(); i++) {
                    tokens.get(i).assignIdentity("fixture:" + i);
                }
                NormalizationRecorder recorder = invocation.getArgument(2);
                recorder.initialize(() -> tokens);
                return tokens;
            }).when(configuredLanguage).parse(anySet(), anyBoolean(), any(NormalizationRecorder.class));
        }
        var options = getDefaultOptions("normalization").with().language(language)
                .normalizationAnalysisOptions(new NormalizationAnalysisOptions().withEnabled(true)).build();

        var result = JPlag.run(options);

        var recorders = ArgumentCaptor.forClass(NormalizationRecorder.class);
        verify(disabledLanguage, atLeastOnce()).parse(anySet(), eq(false), recorders.capture());
        verify(enabledLanguage, atLeastOnce()).parse(anySet(), eq(true), recorders.capture());
        var capturedRecorders = recorders.getAllValues();
        Assertions.assertFalse(capturedRecorders.contains(NormalizationRecorder.DISABLED));
        Assertions.assertEquals(capturedRecorders.size(), capturedRecorders.stream().distinct().count());
        Assertions.assertSame(enabledLanguage, result.getOptions().language());
        Assertions.assertTrue(result.getOptions().normalize());
        Assertions.assertFalse(result.getAllComparisons().isEmpty());
        for (var submission : result.getSubmissions().getSubmissions()) {
            var history = submission.getNormalizationHistory().orElseThrow();
            Assertions.assertEquals(submission.getTokenList(), history.baseline());
            Assertions.assertTrue(history.entries().isEmpty());
        }
        Assertions.assertSame(language, options.language());
        Assertions.assertFalse(options.normalize());
    }

    @Test
    void testInsertionNormalization() {
        assertIterableEquals(originalTokenString, tokenStringMap.get("SquaresInserted.java"));
    }

    @Test
    void testReorderingNormalization() {
        assertIterableEquals(originalTokenString, tokenStringMap.get("SquaresReordered.java"));
    }

    @Test
    void testInsertionReorderingNormalization() {
        assertIterableEquals(originalTokenString, tokenStringMap.get("SquaresInsertedReordered.java"));
    }
}
