package de.jplag.reporting.jsonfactory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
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
import de.jplag.analysis.ConfigurationResult;
import de.jplag.analysis.NormalizationAnalysis;
import de.jplag.analysis.NormalizationSnapshot;
import de.jplag.analysis.delta.DeltaRecorder;
import de.jplag.exceptions.FileException;
import de.jplag.java.JavaLanguage;
import de.jplag.options.JPlagOptions;
import de.jplag.reporting.reportobject.ReportObjectFactory;
import de.jplag.util.RelativePath;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

class NormalizationReportWriterTest {
    private static final ObjectMapper MAPPER = new ObjectMapper();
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
        var baseline = new ConfigurationResult(List.of(), result(false, first, second));
        var reporting = result(true, first, second);
        var normalized = new ConfigurationResult(List.of(() -> "selected"), reporting);
        var snapshot = NormalizationSnapshot.from(new NormalizationAnalysis.Result(List.of(baseline, normalized), normalized));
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
                    JsonNode stream = payload.get("streams").get(index);
                    assertEquals(snapshot.configurations().get(index).id(), stream.get("configurationId").asText());
                    assertEquals(2, stream.get("tokens").size());
                    String sourcePath = stream.get("tokens").get(0).get("region").get("file").asText();
                    assertEquals(submissionId + "/nested/Main.java", sourcePath);
                    var sourceEntry = zip.getEntry("files/" + sourcePath);
                    assertNotNull(sourceEntry);
                    try (var source = zip.getInputStream(sourceEntry)) {
                        assertEquals(Files.readString(directory.resolve(sourcePath)),
                                new String(source.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
                    }
                }
                JsonNode baselineKey = payload.get("streams").get(0).get("tokens").get(0).get("correspondenceKey");
                assertTrue(baselineKey.isIntegralNumber());
                assertEquals(baselineKey, payload.get("streams").get(1).get("tokens").get(0).get("correspondenceKey"));
                JsonNode core = MAPPER.readTree(zip.getInputStream(zip.getEntry("tokens/" + submissionId + ".json")));
                assertEquals(baselineKey, core.get(0).get("correspondenceKey"));
                assertEquals(payload.get("streams").get(1).get("tokens").get(1).get("correspondenceKey"), core.get(1).get("correspondenceKey"));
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
        var baseline = new ConfigurationResult(List.of(), result(false, first, second, excluded));
        first.setTokenList(List.of(token(file, 1, "main-statement"), token(file, 1, "same-region-statement"), token(file, 1, "added-statement"),
                token(file, 8, "reporting-statement"), token(unavailable, 1, "unavailable-statement"), token(unavailable, 8, "reporting-unavailable"),
                fileEnd(file)));
        var reporting = result(true, first, second, excluded);
        var fullyNormalized = new ConfigurationResult(List.of(() -> "Z", () -> "A"), reporting);
        reporting.setNormalizationAnalysis(
                NormalizationSnapshot.from(new NormalizationAnalysis.Result(List.of(baseline, fullyNormalized), fullyNormalized)));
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
        JsonNode baselineStream = data.get("streams").get(0);
        JsonNode reportingStream = data.get("streams").get(1);
        JsonNode coreTokens = json(writer, "tokens/first.json");
        for (int index = 0; index < coreTokens.size(); index++) {
            assertEquals(reportingStream.get("tokens").get(index).get("correspondenceKey"), coreTokens.get(index).get("correspondenceKey"));
        }
        assertEquals(Set.of("configurationId", "tokens"), fields(baselineStream));
        assertEquals(baselineConfiguration.get("id"), baselineStream.get("configurationId"));
        assertEquals(reportingConfiguration.get("id"), reportingStream.get("configurationId"));
        JsonNode tokens = baselineStream.get("tokens");
        assertEquals(baselineTokens.size(), tokens.size());
        assertEquals(7, reportingStream.get("tokens").size());
        for (JsonNode stream : data.get("streams")) {
            for (int index = 0; index < stream.get("tokens").size(); index++) {
                JsonNode token = stream.get("tokens").get(index);
                assertEquals(index, token.get("index").asInt());
                assertEquals(Set.of("index", "type", "region", "transformations", "fileEnd", "correspondenceKey"), fields(token));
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
        assertTrue(reportingStream.get("tokens").get(0).get("transformations").isEmpty());
        JsonNode region = tokens.get(0).get("region");
        assertEquals(Set.of("file", "startLine", "startColumn", "endLine", "endColumn"), fields(region));
        assertEquals("first/nested/Main.java", region.get("file").asText());
        assertEquals(1, region.get("startLine").asInt());
        assertEquals(2, region.get("startColumn").asInt());
        assertEquals(2, region.get("endLine").asInt());
        assertEquals(7, region.get("endColumn").asInt());
        assertTrue(tokens.get(4).get("region").isNull());
        assertTrue(tokens.get(5).get("region").isNull());
        assertTrue(tokens.get(6).get("region").isNull());
        assertFalse(data.toString().contains(directory.toString().replace("\\", "\\\\")));
        assertFalse(data.toString().contains(directory.toString().replace('\\', '/')));
        assertFalse(data.toString().contains("not-archived"));

        JsonNode reportingTokens = reportingStream.get("tokens");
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
        var baseline = new ConfigurationResult(List.of(), result(false, first, second));
        Path file = first.getFiles().iterator().next();
        first.setTokenList(List.of(token(file, 1, "main-statement"), fileEnd(file)));
        var reporting = result(true, first, second);
        var normalized = new ConfigurationResult(List.of(), reporting);
        reporting.setNormalizationAnalysis(NormalizationSnapshot.from(new NormalizationAnalysis.Result(List.of(baseline, normalized), normalized)));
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

        JsonNode baselineToken = data.get("streams").get(0).get("tokens").get(0);
        JsonNode reportingToken = data.get("streams").get(1).get("tokens").get(0);
        assertTrue(baselineToken.get("region").isNull());
        assertTrue(reportingToken.get("region").isNull());
        assertTrue(baselineToken.get("correspondenceKey").isIntegralNumber());
        assertEquals(baselineToken.get("correspondenceKey"), reportingToken.get("correspondenceKey"));
    }

    @Test
    void exportsRecordedEffectsInTokenAndMatchTransformationLists() throws Exception {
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
        var baseline = new ConfigurationResult(List.of(), result(false, first, second));
        var recorder = new DeltaRecorder();
        recorder.initialize(() -> before);
        recorder.beginScope("rewrite", () -> before);
        recorder.capture(() -> after);
        recorder.endScope();
        first.setTokenList(after);
        doReturn(Optional.of(recorder.complete(after))).when(first).getNormalizationHistory();
        var reporting = result(true, List.of(new Match(0, 0, 1, 1), new Match(1, 1, 1, 1)), first, second);
        var normalized = new ConfigurationResult(List.of(() -> "rewrite"), reporting);
        reporting.setNormalizationAnalysis(NormalizationSnapshot.from(new NormalizationAnalysis.Result(List.of(baseline, normalized), normalized)));

        var writer = export(reporting);

        JsonNode tokens = json(writer, "normalization/first.json").get("streams").get(1).get("tokens");
        assertEquals(MAPPER.valueToTree(List.of("rewrite")), tokens.get(0).get("transformations"));
        assertTrue(tokens.get(1).get("transformations").isEmpty());
        assertEquals(MAPPER.valueToTree(List.of("rewrite")), tokens.get(2).get("transformations"));
        JsonNode matches = json(writer, "comparisons/first-second.json").get("matches");
        assertEquals(MAPPER.valueToTree(List.of("rewrite")), matches.get(0).get("transformationsInFirst"));
        assertTrue(matches.get(0).get("transformationsInSecond").isEmpty());
        assertTrue(matches.get(1).get("transformationsInFirst").isEmpty());
    }

    @Test
    void identityKeysSurviveDifferentArchivedRegionsWithoutExportingIdentity() throws Exception {
        var first = submission("first");
        var second = submission("second");
        Path file = first.getFiles().iterator().next();
        first.setTokenList(List.of(fileEnd(file), token(file, 1, "private-node-anchor"), token(file, 1, "same-region-statement")));
        var baseline = new ConfigurationResult(List.of(), result(false, first, second));
        first.setTokenList(List.of(token(file, 8, "private-node-anchor"), token(file, 8, "same-region-statement"), fileEnd(file)));
        var reporting = result(true, first, second);
        var normalized = new ConfigurationResult(List.of(), reporting);
        reporting.setNormalizationAnalysis(NormalizationSnapshot.from(new NormalizationAnalysis.Result(List.of(baseline, normalized), normalized)));

        JsonNode data = json(export(reporting), "normalization/first.json");

        JsonNode baselineTokens = data.get("streams").get(0).get("tokens");
        JsonNode reportingTokens = data.get("streams").get(1).get("tokens");
        JsonNode baselineToken = baselineTokens.get(1);
        JsonNode reportingToken = reportingTokens.get(0);
        assertEquals(1, baselineToken.get("index").asInt());
        assertEquals(0, reportingToken.get("index").asInt());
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
        assertEquals(Set.of("index", "type", "region", "transformations", "fileEnd", "correspondenceKey"), fields(baselineToken));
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
        var baseline = new ConfigurationResult(List.of(), result(false, first, second));
        first.setTokenList(List.of(token(file, 8, "unarchived"), token(file, 8, "archived")));
        var reporting = result(true, first, second);
        var normalized = new ConfigurationResult(List.of(), reporting);
        reporting.setNormalizationAnalysis(NormalizationSnapshot.from(new NormalizationAnalysis.Result(List.of(baseline, normalized), normalized)));

        JsonNode data = json(export(reporting), "normalization/first.json");

        JsonNode baselineTokens = data.get("streams").get(0).get("tokens");
        JsonNode reportingTokens = data.get("streams").get(1).get("tokens");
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
        var baseline = new ConfigurationResult(List.of(), result(false, first, second));
        second.setTokenList(List.of(token(file, 4, "private-common-anchor"), token(file, 4, "private-added-anchor"), fileEnd(file)));
        var middle = new ConfigurationResult(List.of(() -> "middle"), result(true, second, third));
        second.setTokenList(List.of(token(file, 8, "private-common-anchor"), token(file, 8, "private-added-anchor"), fileEnd(file)));
        var reporting = new ConfigurationResult(List.of(() -> "last"), result(true, first, second, third));
        var snapshot = NormalizationSnapshot.from(new NormalizationAnalysis.Result(List.of(baseline, middle, reporting), reporting));
        var writer = new TestableReportWriter();
        new NormalizationReportWriter(writer).write(snapshot,
                Map.of(first.getRoot(), "first", second.getRoot(), "second", third.getRoot(), "third", directory.resolve("missing"), "missing"),
                Map.of());

        JsonNode metadata = json(writer, "normalizationAnalysis.json");
        assertEquals(3, metadata.get("configurations").size());
        assertEquals(Set.of("first", "second", "third"), fields(metadata.get("submissions")));
        JsonNode firstData = json(writer, "normalization/first.json");
        JsonNode secondData = json(writer, "normalization/second.json");
        JsonNode thirdData = json(writer, "normalization/third.json");
        String baselineId = snapshot.configurations().get(0).id();
        String middleId = snapshot.configurations().get(1).id();
        String reportingId = snapshot.configurations().get(2).id();
        assertEquals(List.of(baselineId, reportingId), firstData.get("streams").findValuesAsText("configurationId"));
        assertEquals(List.of(baselineId, middleId, reportingId), secondData.get("streams").findValuesAsText("configurationId"));
        assertEquals(List.of(middleId, reportingId), thirdData.get("streams").findValuesAsText("configurationId"));
        for (JsonNode data : List.of(firstData, secondData, thirdData)) {
            assertEquals(Set.of("streams"), fields(data));
            JsonNode key = data.get("streams").get(0).get("tokens").get(0).get("correspondenceKey");
            assertTrue(key.isIntegralNumber());
            for (JsonNode stream : data.get("streams")) {
                JsonNode token = stream.get("tokens").get(0);
                assertTrue(token.get("region").isNull());
                assertEquals(key, token.get("correspondenceKey"));
            }
        }

        JsonNode secondStreams = secondData.get("streams");
        assertEquals(2, secondStreams.get(0).get("tokens").size());
        JsonNode addedKey = secondStreams.get(1).get("tokens").get(1).get("correspondenceKey");
        assertTrue(addedKey.isIntegralNumber());
        assertEquals(addedKey, secondStreams.get(2).get("tokens").get(1).get("correspondenceKey"));
        assertNotEquals(secondStreams.get(0).get("tokens").get(0).get("correspondenceKey"), addedKey);
        assertFalse(secondData.toString().contains("private-common-anchor"));
        assertFalse(secondData.toString().contains("private-added-anchor"));
    }

    @Test
    void snapshotIsDetachedImmutableAndContainsNoResultCycle() throws Exception {
        var first = submission("first");
        Path root = first.getRoot();
        var baseline = new ConfigurationResult(List.of(), result(false, first));
        List<Normalization> selection = new ArrayList<>(List.of(() -> "first", () -> "second"));
        var reporting = new ConfigurationResult(selection, result(true, first));
        var snapshot = NormalizationSnapshot.from(new NormalizationAnalysis.Result(List.of(baseline, reporting), reporting));
        first.setTokenList(List.of());
        selection.clear();
        reporting.result().setNormalizationAnalysis(snapshot);

        assertEquals(List.of("first", "second"), snapshot.configurations().get(1).normalizations());
        assertEquals(2, snapshot.submissions().get(root).streams().get(0).tokens().size());
        assertThrows(UnsupportedOperationException.class, () -> snapshot.submissions().clear());
        assertThrows(UnsupportedOperationException.class, () -> snapshot.configurations().clear());
        assertDetached(snapshot);
    }

    @Test
    void runAttachesSnapshotToReportingResultOnly() throws Exception {
        var first = submission("first");
        var baseline = result(false, first);
        var reporting = result(true, first);
        var language = mock(NormalizableLanguage.class);
        when(language.availableNormalizations()).thenReturn(List.of(() -> "selected"));
        when(language.withNormalizations(any())).thenReturn(language);
        try (var jplag = mockStatic(JPlag.class)) {
            jplag.when(() -> JPlag.runConfiguration(argThat(options -> options.normalizationAnalysisOptions().enabled()))).thenReturn(baseline,
                    reporting);
            assertSame(reporting, NormalizationAnalysis.run(language, reporting.getOptions()));
        }
        assertTrue(baseline.getNormalizationAnalysis().isEmpty());
        assertTrue(reporting.getNormalizationAnalysis().isPresent());
    }

    private void assertDetached(Object value) throws Exception {
        if (value == null || value instanceof Path) {
            return;
        }
        assertFalse(value instanceof JPlagResult || value instanceof ConfigurationResult || value instanceof Token);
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
        return MAPPER.valueToTree(entry);
    }

    private Set<String> fields(JsonNode node) {
        Set<String> fields = new LinkedHashSet<>();
        node.fieldNames().forEachRemaining(fields::add);
        return fields;
    }
}
