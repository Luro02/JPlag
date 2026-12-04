package de.jplag.reporting.reportobject;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.zip.ZipFile;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.jplag.JPlag;
import de.jplag.JPlagResult;
import de.jplag.Submission;
import de.jplag.Token;
import de.jplag.Version;
import de.jplag.exceptions.ExitException;
import de.jplag.java.JavaLanguage;
import de.jplag.merging.MergingOptions;
import de.jplag.options.JPlagOptions;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

class ReportObjectFactoryTest {
    protected static final Path BASE_PATH = Path.of("..", "core", "src", "test", "resources", "de", "jplag", "samples");

    private static final String BASECODE = "basecode";
    private static final String BASECODE_BASE = "basecode-base";
    private static final ObjectMapper MAPPER = JsonMapper.builderWithJackson2Defaults().build();

    @Test
    void testVersionLoading() {
        Assertions.assertNotNull(ReportObjectFactory.REPORT_VIEWER_VERSION);
        Assertions.assertNotEquals(Version.DEVELOPMENT, ReportObjectFactory.REPORT_VIEWER_VERSION);
    }

    @Test
    void testCreateAndSaveReportWithBasecode() throws ExitException, IOException {
        Path submissionDir = BASE_PATH.resolve(BASECODE);
        Path basecodeDir = BASE_PATH.resolve(BASECODE_BASE);
        JPlagOptions options = new JPlagOptions(new JavaLanguage(), Set.of(submissionDir), Set.of()).withBaseCodeSubmissionDirectory(basecodeDir);
        JPlagResult result = JPlag.run(options);
        Path testResult = Files.createTempFile("result", ".jplag");

        ReportObjectFactory reportObjectFactory = new ReportObjectFactory(testResult);
        reportObjectFactory.createAndSaveReport(result);

        assertNotNull(result);
        assertTrue(isArchive(testResult));
    }

    @Test
    void exportsExactTilesAroundAnUnmatchedGap(@TempDir Path directory) throws ExitException, IOException {
        var options = new JPlagOptions(new JavaLanguage(), Set.of(BASE_PATH.resolve("merging")), Set.of())
                .withMergingOptions(new MergingOptions(true, 1, 10, 0));
        var result = JPlag.run(options);
        Path archive = directory.resolve("merged.jplag");
        new ReportObjectFactory(archive).createAndSaveReport(result);

        try (var zip = new ZipFile(archive.toFile())) {
            JsonNode comparisonsForFirst = readEntry(zip, "submissionMappings.json").get("submissionIdsToComparisonFileName").get("sanityA.java");
            assertTrue(comparisonsForFirst.size() > 1);
            String comparisonFile = comparisonsForFirst.get("sanityB.java").asText();
            JsonNode match = readEntry(zip, "comparisons/" + comparisonFile).get("matches").get(0);
            assertEquals(MAPPER.readTree("""
                    [{"startOfFirst":5,"startOfSecond":3,"length":6}, {"startOfFirst":11,"startOfSecond":12,"length":6}]
                    """), match.get("tiles"));

            String firstPath = "tokens/sanityA.java.json";
            assertEquals(1, zip.stream().filter(entry -> entry.getName().equals(firstPath)).count());
            JsonNode firstTokens = readEntry(zip, firstPath);
            JsonNode secondTokens = readEntry(zip, "tokens/sanityB.java.json");
            assertEquals("J_IF_BEGIN", secondTokens.get(9).get("type").asText());
            assertEquals("J_VARDEF", firstTokens.get(11).get("type").asText());
            assertEquals("J_VARDEF", secondTokens.get(12).get("type").asText());
            assertEquals("sanityA.java/sanityA.java", firstTokens.get(11).get("region").get("file").asText());
            assertTrue(firstTokens.get(firstTokens.size() - 1).get("fileEnd").asBoolean());
        }
    }

    @Test
    void writesReportForTokensReplacedAfterParsing(@TempDir Path directory) throws ExitException, IOException {
        var result = JPlag.run(new JPlagOptions(new JavaLanguage(), Set.of(BASE_PATH.resolve("merging")), Set.of()));
        Submission submission = result.getAllComparisons().getFirst().firstSubmission();
        submission.setTokenList(submission.getTokenList().stream().map(ReportObjectFactoryTest::copyWithoutIdentity).toList());

        Path archive = directory.resolve("replaced.jplag");
        new ReportObjectFactory(archive).createAndSaveReport(result);

        assertTrue(isArchive(archive));
    }

    private static Token copyWithoutIdentity(Token token) {
        return new Token(token.getType(), token.getFile(), token.getStartLine(), token.getStartColumn(), token.getEndLine(), token.getEndColumn(),
                token.getLength());
    }

    private JsonNode readEntry(ZipFile zip, String path) throws IOException {
        try (var input = zip.getInputStream(zip.getEntry(path))) {
            return MAPPER.readTree(input);
        }
    }

    /**
     * Checks if the given file is a valid archive.
     * @param file The file to check
     * @return True, if file is an archive
     */
    private static boolean isArchive(Path file) throws IOException {
        int fileSignature;
        try (RandomAccessFile randomAccessFile = new RandomAccessFile(file.toFile(), "r")) {
            fileSignature = randomAccessFile.readInt();
        }
        return fileSignature == 0x504B0304 || fileSignature == 0x504B0506 || fileSignature == 0x504B0708;
    }

}
