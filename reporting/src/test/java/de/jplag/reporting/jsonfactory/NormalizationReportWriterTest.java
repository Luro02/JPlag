package de.jplag.reporting.jsonfactory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.when;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.zip.ZipFile;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.jplag.JPlag;
import de.jplag.JPlagComparison;
import de.jplag.JPlagResult;
import de.jplag.Match;
import de.jplag.NormalizableLanguage;
import de.jplag.Normalization;
import de.jplag.Submission;
import de.jplag.SubmissionSet;
import de.jplag.Token;
import de.jplag.TokenType;
import de.jplag.analysis.Correspondence;
import de.jplag.analysis.NormalizationAnalysis;
import de.jplag.analysis.NormalizationSnapshot;
import de.jplag.analysis.NormalizationSnapshot.CapturedRun;
import de.jplag.analysis.NormalizationSnapshot.Configuration;
import de.jplag.analysis.delta.DeltaRecorder;
import de.jplag.exceptions.FileException;
import de.jplag.java.JavaLanguage;
import de.jplag.options.JPlagOptions;
import de.jplag.reporting.reportobject.ReportObjectFactory;
import de.jplag.util.RelativePath;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

class NormalizationReportWriterTest {
    private static final ObjectMapper MAPPER = JsonMapper.builderWithJackson2Defaults().build();
    private static final TokenType STATEMENT = () -> "statement description";

    /**
     * Temporary root for source submissions and report archives.
     */
    @TempDir
    Path directory;

    @Test
    void ordinaryReportHasNoInspectorEntries() throws Exception {
        var first = submission("first");
        var second = submission("second");
        var result = result(false, first, second);
        var writer = export(result);

        assertFalse(writer.jsonEntries.keySet().stream().anyMatch(path -> path.toString().startsWith("normalization")));
    }

    @Test
    void roundTripsInspectorDataAndSourcePathsThroughZipWriter() throws Exception {
        var first = submission("first");
        var second = submission("second");
        var baseline = capture(0, List.of(), result(false, first, second));
        var reporting = result(true, first, second);
        var normalized = capture(1, List.of("selected"), reporting);
        var snapshot = NormalizationSnapshot.from(List.of(baseline, normalized));
        reporting.setNormalizationAnalysis(snapshot);
        Path archive = directory.resolve("normalization.jplag");

        new ReportObjectFactory(archive).createAndSaveReport(reporting);

        try (var zip = new ZipFile(archive.toFile())) {
            JsonNode metadata = MAPPER.readTree(zip.getInputStream(zip.getEntry("normalizationAnalysis.json")));
            assertEquals(MAPPER.valueToTree(snapshot.configurations()), metadata.get("configurations"));
            assertEquals(snapshot.baselineConfigurationId(), metadata.get("baselineConfigurationId").asText());
            assertEquals(Set.of("first", "second"), fields(metadata.get("submissions")));
            for (String submissionId : List.of("first", "second")) {
                String payloadPath = metadata.get("submissions").get(submissionId).asText();
                assertEquals("normalization/" + submissionId + ".json", payloadPath);
                JsonNode payload = MAPPER.readTree(zip.getInputStream(zip.getEntry(payloadPath)));
                assertEquals(Set.of("streams"), fields(payload));
                assertEquals(2, payload.get("streams").size());
                for (int index = 0; index < snapshot.configurations().size(); index++) {
                    JsonNode stream = payload.get("streams").get(snapshot.configurations().get(index).id());
                    assertEquals(2, stream.size());
                    String sourcePath = stream.get(0).get("region").get("file").asText();
                    assertEquals(submissionId + "/nested/Main.java", sourcePath);
                    var sourceEntry = zip.getEntry("files/" + sourcePath);
                    assertNotNull(sourceEntry);
                    try (var source = zip.getInputStream(sourceEntry)) {
                        assertEquals(Files.readString(directory.resolve(sourcePath)),
                                new String(source.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
                    }
                }
                JsonNode baselineKey = payload.get("streams").get("configuration-0").get(0).get("correspondenceKey");
                assertTrue(baselineKey.isIntegralNumber());
                assertEquals(baselineKey, payload.get("streams").get("configuration-1").get(0).get("correspondenceKey"));
                JsonNode core = MAPPER.readTree(zip.getInputStream(zip.getEntry("tokens/" + submissionId + ".json")));
                assertEquals(baselineKey, core.get(0).get("correspondenceKey"));
                assertEquals(payload.get("streams").get("configuration-1").get(1).get("correspondenceKey"), core.get(1).get("correspondenceKey"));
            }
        }
    }

    @Test
    void exportsExactSchemaWithIndicesExclusiveRegionsAndCorrespondenceKeys() throws Exception {
        var first = spy(submission("first"));
        var second = submission("second");
        var excluded = submission("excluded");
        Path file = first.getFiles().iterator().next();
        doReturn(Map.of(file, 5)).when(first).getTokenCountPerFile();
        Path unavailable = directory.resolve("not-archived.java");
        Token unlocated = new Token(STATEMENT, file, -1, -1, -1, -1, -1);
        unlocated.assignIdentity("unlocated-statement");
        List<Token> baselineTokens = List.of(token(file, 1, "main-statement"), fileEnd(file), token(file, 1, "same-region-statement"),
                token(file, 4, "baseline-statement"), token(unavailable, 1, "unavailable-statement"), token(unavailable, 4, "baseline-unavailable"),
                unlocated, fileEnd(unavailable));
        first.setTokenList(baselineTokens);
        var baseline = capture(0, List.of(), result(false, first, second, excluded));
        first.setTokenList(List.of(token(file, 1, "main-statement"), token(file, 1, "same-region-statement"), token(file, 1, "added-statement"),
                token(file, 8, "reporting-statement"), token(unavailable, 1, "unavailable-statement"), token(unavailable, 8, "reporting-unavailable"),
                fileEnd(file)));
        var reporting = result(true, first, second, excluded);
        var fullyNormalized = capture(1, List.of("Z", "A"), reporting);
        reporting.setNormalizationAnalysis(NormalizationSnapshot.from(List.of(baseline, fullyNormalized)));
        var writer = export(reporting);
        JsonNode metadata = json(writer, "normalizationAnalysis.json");

        assertEquals(Set.of("configurations", "baselineConfigurationId", "submissions"), fields(metadata));
        assertEquals(2, metadata.get("configurations").size());
        var baselineConfiguration = metadata.get("configurations").get(0);
        var reportingConfiguration = metadata.get("configurations").get(1);
        assertEquals(Set.of("id", "name", "normalizations", "normalize"), fields(reportingConfiguration));
        assertEquals("Baseline", baselineConfiguration.get("name").asText());
        assertEquals("Fully normalized", reportingConfiguration.get("name").asText());
        assertEquals(List.of("Z", "A"), MAPPER.convertValue(reportingConfiguration.get("normalizations"), List.class));
        assertFalse(baselineConfiguration.get("normalize").asBoolean());
        assertTrue(reportingConfiguration.get("normalize").asBoolean());
        assertEquals(baselineConfiguration.get("id"), metadata.get("baselineConfigurationId"));
        assertEquals(Set.of("first", "second"), fields(metadata.get("submissions")));
        assertEquals("normalization/first.json", metadata.get("submissions").get("first").asText());
        assertFalse(writer.jsonEntries.containsKey(RelativePath.of("normalization", "excluded.json")));

        JsonNode data = json(writer, "normalization/first.json");
        assertEquals(Set.of("streams"), fields(data));
        JsonNode baselineStream = data.get("streams").get("configuration-0");
        JsonNode reportingStream = data.get("streams").get("configuration-1");
        JsonNode coreTokens = json(writer, "tokens/first.json");
        for (int index = 0; index < coreTokens.size(); index++) {
            assertEquals(reportingStream.get(index).get("correspondenceKey"), coreTokens.get(index).get("correspondenceKey"));
        }
        JsonNode tokens = baselineStream;
        assertEquals(baselineTokens.size(), tokens.size());
        assertEquals(7, reportingStream.size());
        for (JsonNode stream : data.get("streams")) {
            for (JsonNode token : stream) {
                assertEquals(Set.of("type", "region", "transformations", "fileEnd", "correspondenceKey"), fields(token));
                if (token.get("fileEnd").asBoolean()) {
                    assertTrue(token.get("region").isNull());
                    assertTrue(token.get("correspondenceKey").isIntegralNumber());
                }
            }
        }
        assertEquals("statement description", tokens.get(0).get("type").asText());
        assertFalse(tokens.get(0).get("fileEnd").asBoolean());
        assertTrue(tokens.get(0).get("transformations").isEmpty());
        assertEquals("FILE_END", tokens.get(1).get("type").asText());
        assertTrue(tokens.get(1).get("fileEnd").asBoolean());
        assertTrue(tokens.get(1).get("region").isNull());
        assertTrue(reportingStream.get(0).get("transformations").isEmpty());
        JsonNode region = tokens.get(0).get("region");
        assertEquals(Set.of("file", "startLine", "startColumn", "endLine", "endColumn"), fields(region));
        assertEquals("first/nested/Main.java", region.get("file").asText());
        assertEquals(1, region.get("startLine").asInt());
        assertEquals(2, region.get("startColumn").asInt());
        assertEquals(2, region.get("endLine").asInt());
        // The token's final character is in column 7, so its exclusive region ends at column 8.
        assertEquals(8, region.get("endColumn").asInt());
        assertTrue(tokens.get(4).get("region").isNull());
        assertTrue(tokens.get(5).get("region").isNull());
        assertTrue(tokens.get(6).get("region").isNull());
        assertFalse(data.toString().contains(directory.toString().replace("\\", "\\\\")));
        assertFalse(data.toString().contains(directory.toString().replace('\\', '/')));
        assertFalse(data.toString().contains("not-archived"));

        JsonNode reportingTokens = reportingStream;
        JsonNode sharedKey = tokens.get(0).get("correspondenceKey");
        assertTrue(sharedKey.isIntegralNumber());
        assertEquals(sharedKey, reportingTokens.get(0).get("correspondenceKey"));
        JsonNode sameRegionKey = tokens.get(2).get("correspondenceKey");
        assertTrue(sameRegionKey.isIntegralNumber());
        assertNotEquals(sharedKey, sameRegionKey);
        assertEquals(sameRegionKey, reportingTokens.get(1).get("correspondenceKey"));
        JsonNode addedKey = reportingTokens.get(2).get("correspondenceKey");
        assertTrue(addedKey.isIntegralNumber());
        assertNotEquals(sharedKey, addedKey);
        assertNotEquals(sameRegionKey, addedKey);
        JsonNode baselineOnlyKey = tokens.get(3).get("correspondenceKey");
        JsonNode reportingOnlyKey = reportingTokens.get(3).get("correspondenceKey");
        assertTrue(baselineOnlyKey.isIntegralNumber());
        assertTrue(reportingOnlyKey.isIntegralNumber());
        assertNotEquals(sharedKey, baselineOnlyKey);
        assertNotEquals(sharedKey, reportingOnlyKey);
        assertNotEquals(baselineOnlyKey, reportingOnlyKey);

        JsonNode unavailableKey = tokens.get(4).get("correspondenceKey");
        assertTrue(unavailableKey.isIntegralNumber());
        assertNotEquals(sharedKey, unavailableKey);
        assertEquals(unavailableKey, reportingTokens.get(4).get("correspondenceKey"));
        assertTrue(tokens.get(5).get("correspondenceKey").isIntegralNumber());
        assertTrue(reportingTokens.get(5).get("correspondenceKey").isIntegralNumber());
        assertNotEquals(tokens.get(5).get("correspondenceKey"), reportingTokens.get(5).get("correspondenceKey"));
        assertTrue(tokens.get(6).get("correspondenceKey").isIntegralNumber());
    }

    @Test
    void missingArchivedSourceRetainsCorrespondenceKeys() throws Exception {
        var first = submission("first");
        var second = submission("second");
        var baseline = capture(0, List.of(), result(false, first, second));
        Path file = first.getFiles().iterator().next();
        first.setTokenList(List.of(token(file, 1, "main-statement"), fileEnd(file)));
        var reporting = result(true, first, second);
        var normalized = capture(1, List.of(), reporting);
        reporting.setNormalizationAnalysis(NormalizationSnapshot.from(List.of(baseline, normalized)));
        Files.delete(file);
        var writer = new TestableReportWriter() {
            @Override
            public void addFileContentEntry(RelativePath path, Path original) throws java.io.IOException {
                // Match ZipWriter's behavior: an unavailable source is not archived, but the report is still written.
                if (Files.isRegularFile(original)) {
                    super.addFileContentEntry(path, original);
                }
            }
        };
        new ReportObjectFactory(writer).createAndSaveReport(reporting);

        JsonNode data = json(writer, "normalization/first.json");

        JsonNode baselineToken = data.get("streams").get("configuration-0").get(0);
        JsonNode reportingToken = data.get("streams").get("configuration-1").get(0);
        assertTrue(baselineToken.get("region").isNull());
        assertTrue(reportingToken.get("region").isNull());
        assertTrue(baselineToken.get("correspondenceKey").isIntegralNumber());
        assertEquals(baselineToken.get("correspondenceKey"), reportingToken.get("correspondenceKey"));
    }

    @Test
    void exportsRecordedEffectsInTokenTransformationLists() throws Exception {
        var first = spy(submission("first"));
        var second = submission("second");
        Path file = first.getFiles().iterator().next();
        Token original = token(file, 1, "changed");
        Token unchanged = token(file, 3, "unchanged");
        Token removed = token(file, 5, "removed");
        Token changed = token(() -> "rewritten statement", file, 1, "changed");
        Token added = token(file, 4, "added");
        Token fileEnd = fileEnd(file);
        List<Token> before = List.of(original, unchanged, removed, fileEnd);
        List<Token> after = List.of(changed, unchanged, added, fileEnd);

        first.setTokenList(before);
        Path secondFile = second.getFiles().iterator().next();
        second.setTokenList(List.of(token(secondFile, 1, "main-statement"), token(secondFile, 3, "second-statement"), fileEnd(secondFile)));
        var baseline = capture(0, List.of(), result(false, first, second));
        var recorder = new DeltaRecorder();
        recorder.initialize(() -> before);
        recorder.record(() -> "rewrite", () -> after);
        first.setTokenList(after);
        doReturn(Optional.of(recorder.complete())).when(first).getNormalizationHistory();
        var reporting = result(true, first, second);
        var normalized = capture(1, List.of("rewrite"), reporting);
        reporting.setNormalizationAnalysis(NormalizationSnapshot.from(List.of(baseline, normalized)));

        var writer = export(reporting);

        JsonNode payload = json(writer, "normalization/first.json");
        assertEquals(Set.of("streams"), fields(payload));
        JsonNode tokens = payload.at("/streams/configuration-1");
        JsonNode rewrite = MAPPER.valueToTree(List.of("rewrite"));
        assertEquals(rewrite, tokens.get(0).get("transformations"));
        assertTrue(tokens.get(1).get("transformations").isEmpty());
        assertEquals(rewrite, tokens.get(2).get("transformations"));
    }

    @Test
    void exportsAttributedNormalizationsOfEachMatch() throws Exception {
        var first = submission("first");
        var second = submission("second");
        for (Submission submission : List.of(first, second)) {
            Path file = submission.getFiles().iterator().next();
            submission.setTokenList(List.of(token(file, 1, "a"), token(file, 3, "b"), token(file, 5, "c"), token(file, 7, "d")));
        }
        var baseline = capture(0, List.of(), result(false, first, second));
        var named = new Match(0, 0, 2, 2, List.of(new Match.Tile(0, 0, 2)));
        var none = new Match(2, 2, 1, 1, List.of(new Match.Tile(2, 2, 1)));
        var missing = new Match(3, 3, 1, 1, List.of(new Match.Tile(3, 3, 1)));
        var reporting = result(true, List.of(named, none, missing), first, second);
        reporting.setNormalizationAnalysis(NormalizationSnapshot.from(List.of(baseline, capture(1, List.of(), reporting))));
        JPlagComparison comparison = reporting.getAllComparisons().getFirst();
        Normalization sorting = () -> "SORT";
        Normalization renaming = () -> "RENAME";
        reporting.setAttributions(Map.of(comparison, Map.of(new Correspondence("a", "a"), Set.of(sorting), new Correspondence("b", "b"),
                Set.of(sorting, renaming), new Correspondence("c", "c"), Set.of())));

        JsonNode matches = json(export(reporting), "comparisons/first-second.json").get("matches");

        assertEquals(MAPPER.valueToTree(List.of("RENAME", "SORT")), matches.get(0).get("normalizations"));
        assertFalse(matches.get(0).get("attributionIncomplete").asBoolean());
        assertTrue(matches.get(1).get("normalizations").isEmpty());
        assertFalse(matches.get(1).get("attributionIncomplete").asBoolean());
        assertTrue(matches.get(2).get("normalizations").isEmpty());
        assertTrue(matches.get(2).get("attributionIncomplete").asBoolean());
    }

    @Test
    void identityKeysSurviveDifferentArchivedRegionsWithoutExportingIdentity() throws Exception {
        var first = submission("first");
        var second = submission("second");
        Path file = first.getFiles().iterator().next();
        first.setTokenList(List.of(fileEnd(file), token(file, 1, "private-node-anchor"), token(file, 1, "same-region-statement")));
        var baseline = capture(0, List.of(), result(false, first, second));
        first.setTokenList(List.of(token(file, 8, "private-node-anchor"), token(file, 8, "same-region-statement"), fileEnd(file)));
        var reporting = result(true, first, second);
        var normalized = capture(1, List.of(), reporting);
        reporting.setNormalizationAnalysis(NormalizationSnapshot.from(List.of(baseline, normalized)));

        JsonNode data = json(export(reporting), "normalization/first.json");

        JsonNode baselineTokens = data.get("streams").get("configuration-0");
        JsonNode reportingTokens = data.get("streams").get("configuration-1");
        JsonNode baselineToken = baselineTokens.get(1);
        JsonNode reportingToken = reportingTokens.get(0);
        assertEquals(1, baselineToken.get("region").get("startLine").asInt());
        assertEquals(8, reportingToken.get("region").get("startLine").asInt());
        assertTrue(baselineToken.get("correspondenceKey").isIntegralNumber());
        assertEquals(baselineToken.get("correspondenceKey"), reportingToken.get("correspondenceKey"));
        assertEquals(baselineTokens.get(0).get("correspondenceKey"), reportingTokens.get(2).get("correspondenceKey"));
        assertFalse(baselineTokens.get(2).get("region").isNull());
        assertFalse(reportingTokens.get(1).get("region").isNull());
        JsonNode sameRegionKey = baselineTokens.get(2).get("correspondenceKey");
        assertTrue(sameRegionKey.isIntegralNumber());
        assertNotEquals(baselineToken.get("correspondenceKey"), sameRegionKey);
        assertEquals(sameRegionKey, reportingTokens.get(1).get("correspondenceKey"));

        assertEquals(Set.of("streams"), fields(data));
        assertEquals(Set.of("type", "region", "transformations", "fileEnd", "correspondenceKey"), fields(baselineToken));
        assertFalse(data.toString().contains("private-node-anchor"));
    }

    @Test
    void identityKeysAreRetainedWhenArchivedRegionsAreUnavailable() throws Exception {
        var first = spy(submission("first"));
        var second = submission("second");
        Path file = first.getFiles().iterator().next();
        doReturn(Map.of(file, 2)).when(first).getTokenCountPerFile();
        Path unarchived = directory.resolve("private-unarchived.java");
        first.setTokenList(List.of(token(unarchived, 1, "unarchived"), token(file, 1, "archived")));
        var baseline = capture(0, List.of(), result(false, first, second));
        first.setTokenList(List.of(token(file, 8, "unarchived"), token(file, 8, "archived")));
        var reporting = result(true, first, second);
        var normalized = capture(1, List.of(), reporting);
        reporting.setNormalizationAnalysis(NormalizationSnapshot.from(List.of(baseline, normalized)));

        JsonNode data = json(export(reporting), "normalization/first.json");

        JsonNode baselineTokens = data.get("streams").get("configuration-0");
        JsonNode reportingTokens = data.get("streams").get("configuration-1");
        assertTrue(baselineTokens.get(0).get("region").isNull());
        assertEquals("first/nested/Main.java", reportingTokens.get(0).get("region").get("file").asText());
        for (int index = 0; index < 2; index++) {
            JsonNode key = baselineTokens.get(index).get("correspondenceKey");
            assertTrue(key.isIntegralNumber());
            assertEquals(key, reportingTokens.get(index).get("correspondenceKey"));
        }
        assertNotEquals(baselineTokens.get(0).get("correspondenceKey"), baselineTokens.get(1).get("correspondenceKey"));
        assertFalse(data.toString().contains("private-unarchived"));
        assertFalse(data.toString().contains("\"unarchived\""));
        assertFalse(data.toString().contains("\"archived\""));
        assertFalse(data.toString().contains(directory.toString().replace("\\", "\\\\")));
        assertFalse(data.toString().contains(directory.toString().replace('\\', '/')));
    }

    @Test
    void supportsAdditionalConfigurationsAndDoesNotInventMissingStreams() throws Exception {
        var first = submission("first");
        var second = submission("second");
        var third = submission("third");
        Path file = second.getFiles().iterator().next();
        second.setTokenList(List.of(token(file, 1, "private-common-anchor"), fileEnd(file)));
        var baseline = capture(0, List.of(), result(false, first, second));
        second.setTokenList(List.of(token(file, 4, "private-common-anchor"), token(file, 4, "private-added-anchor"), fileEnd(file)));
        var middle = capture(1, List.of("middle"), result(true, second, third));
        second.setTokenList(List.of(token(file, 8, "private-common-anchor"), token(file, 8, "private-added-anchor"), fileEnd(file)));
        var reporting = capture(2, List.of("last"), result(true, first, second, third));
        var snapshot = NormalizationSnapshot.from(List.of(baseline, middle, reporting));
        var missing = submission("missing");
        var report = result(true, first, second, third, missing);
        doReturn(List.of(new JPlagComparison(first, second, List.of(), List.of()), new JPlagComparison(third, missing, List.of(), List.of())))
                .when(report).getComparisons(anyInt());
        report.setNormalizationAnalysis(snapshot);
        var writer = export(report);

        JsonNode metadata = json(writer, "normalizationAnalysis.json");
        assertEquals(3, metadata.get("configurations").size());
        assertEquals(Set.of("first", "second", "third"), fields(metadata.get("submissions")));
        assertTrue(writer.jsonEntries.containsKey(RelativePath.of("tokens", "missing.json")));
        assertFalse(writer.jsonEntries.containsKey(RelativePath.of("normalization", "missing.json")));
        JsonNode firstData = json(writer, "normalization/first.json");
        JsonNode secondData = json(writer, "normalization/second.json");
        JsonNode thirdData = json(writer, "normalization/third.json");
        String baselineId = snapshot.configurations().get(0).id();
        String middleId = snapshot.configurations().get(1).id();
        String reportingId = snapshot.configurations().get(2).id();
        assertEquals(Set.of(baselineId, reportingId), fields(firstData.get("streams")));
        assertEquals(Set.of(baselineId, middleId, reportingId), fields(secondData.get("streams")));
        assertEquals(Set.of(middleId, reportingId), fields(thirdData.get("streams")));
        for (JsonNode data : List.of(firstData, secondData, thirdData)) {
            assertEquals(Set.of("streams"), fields(data));
            JsonNode key = data.get("streams").iterator().next().get(0).get("correspondenceKey");
            assertTrue(key.isIntegralNumber());
            for (JsonNode stream : data.get("streams")) {
                JsonNode token = stream.get(0);
                assertEquals(key, token.get("correspondenceKey"));
            }
        }

        JsonNode secondStreams = secondData.get("streams");
        assertEquals(2, secondStreams.get(baselineId).size());
        JsonNode addedKey = secondStreams.get(middleId).get(1).get("correspondenceKey");
        assertTrue(addedKey.isIntegralNumber());
        assertEquals(addedKey, secondStreams.get(reportingId).get(1).get("correspondenceKey"));
        assertNotEquals(secondStreams.get(baselineId).get(0).get("correspondenceKey"), addedKey);
        assertFalse(secondData.toString().contains("private-common-anchor"));
        assertFalse(secondData.toString().contains("private-added-anchor"));
    }

    @Test
    void snapshotIsDetachedImmutableAndContainsNoResultCycle() throws Exception {
        var first = submission("first");
        Path root = first.getRoot();
        var baseline = capture(0, List.of(), result(false, first));
        List<String> selection = new ArrayList<>(List.of("first", "second"));
        var result = result(true, first);
        var reporting = capture(1, selection, result);
        var snapshot = NormalizationSnapshot.from(List.of(baseline, reporting));
        first.setTokenList(List.of());
        selection.clear();
        result.setNormalizationAnalysis(snapshot);

        assertEquals(List.of("first", "second"), snapshot.configurations().get(1).normalizations());
        assertEquals(2, snapshot.submissions().get(root).streams().firstEntry().getValue().size());
        assertThrows(UnsupportedOperationException.class, () -> snapshot.submissions().clear());
        assertThrows(UnsupportedOperationException.class, () -> snapshot.configurations().clear());
        assertDetached(snapshot);
    }

    @Test
    void baselinePreparesTokensAndOnlyTheReportingConfigurationCompares() throws Exception {
        var first = submission("first");
        var baseline = result(false, first);
        var baselineSubmissions = baseline.getSubmissions();
        var reporting = result(true, first);
        var language = mock(NormalizableLanguage.class);
        when(language.availableNormalizations()).thenReturn(List.of(() -> "selected"));
        when(language.withNormalizations(any())).thenReturn(language);
        try (var jplag = mockStatic(JPlag.class)) {
            jplag.when(() -> JPlag.prepareSubmissions(argThat(options -> !options.normalize()))).thenReturn(baselineSubmissions);
            jplag.when(() -> JPlag.runConfiguration(argThat(JPlagOptions::normalize))).thenReturn(reporting);
            assertSame(reporting, NormalizationAnalysis.run(language, reporting.getOptions()));
            jplag.verify(() -> JPlag.runConfiguration(any()), times(1));
        }
        assertTrue(baseline.getNormalizationAnalysis().isEmpty());
        assertTrue(reporting.getNormalizationAnalysis().isPresent());
    }

    private void assertDetached(Object value) throws Exception {
        if (value == null || value instanceof Path) {
            return;
        }
        assertFalse(value instanceof JPlagResult || value instanceof CapturedRun || value instanceof Token);
        if (value instanceof Map<?, ?> map) {
            for (var entry : map.entrySet()) {
                assertDetached(entry.getKey());
                assertDetached(entry.getValue());
            }
        } else if (value instanceof Iterable<?> iterable) {
            for (Object element : iterable) {
                assertDetached(element);
            }
        } else if (value.getClass().isRecord()) {
            for (var component : value.getClass().getRecordComponents()) {
                assertDetached(component.getAccessor().invoke(value));
            }
        }
    }

    private Submission submission(String name) throws Exception {
        Path root = directory.resolve(name).toAbsolutePath().normalize();
        Path file = root.resolve("nested/Main.java");
        Files.createDirectories(file.getParent());
        Files.writeString(file, "class Main {}\n");
        var submission = new Submission(name, root, true, List.of(file), new JavaLanguage());
        submission.setTokenList(List.of(token(file, 1, "main-statement"), fileEnd(file)));
        return submission;
    }

    private JPlagResult result(boolean normalize, Submission... submissions) {
        return result(normalize, List.of(), submissions);
    }

    private JPlagResult result(boolean normalize, List<Match> matches, Submission... submissions) {
        var submissionSet = mock(SubmissionSet.class);
        when(submissionSet.getSubmissions()).thenReturn(List.of(submissions));
        when(submissionSet.getInvalidSubmissions()).thenReturn(List.of());
        var options = new JPlagOptions(new JavaLanguage(), Set.of(), Set.of()).with().normalize(normalize).build();
        List<JPlagComparison> comparisons = submissions.length < 2 ? List.of()
                : List.of(new JPlagComparison(submissions[0], submissions[1], matches, List.of()));
        var result = spy(new JPlagResult(comparisons, submissionSet, 0, 0, options));
        doReturn(List.of()).when(result).getClusteringResult();
        return result;
    }

    private CapturedRun capture(int index, List<String> names, JPlagResult result) {
        String name = index == 0 ? "Baseline" : "Fully normalized";
        var config = new Configuration("configuration-" + index, name, names, result.getOptions().normalize());
        return NormalizationSnapshot.capture(config, result.getSubmissions());
    }

    private TestableReportWriter export(JPlagResult result) throws FileException {
        var writer = new TestableReportWriter();
        new ReportObjectFactory(writer).createAndSaveReport(result);
        return writer;
    }

    private Token token(Path file, int line, String identity) {
        return token(STATEMENT, file, line, identity);
    }

    private Token token(TokenType type, Path file, int line, String identity) {
        Token token = new Token(type, file, line, 2, line + 1, 7, Token.NO_VALUE);
        token.assignIdentity(identity);
        return token;
    }

    private Token fileEnd(Path file) {
        Token token = Token.fileEnd(file);
        token.assignIdentity("file-end:" + file);
        return token;
    }

    private JsonNode json(TestableReportWriter writer, String path) {
        Object entry = writer.getJsonEntry(RelativePath.of(path.split("/")));
        assertNotNull(entry, path);
        return entry instanceof String json ? MAPPER.readTree(json) : MAPPER.valueToTree(entry);
    }

    private Set<String> fields(JsonNode node) {
        return Set.copyOf(node.propertyNames());
    }
}
