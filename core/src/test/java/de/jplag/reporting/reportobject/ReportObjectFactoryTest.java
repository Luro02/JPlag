package de.jplag.reporting.reportobject;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Path;
import java.util.zip.ZipFile;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.jplag.JPlagResult;
import de.jplag.TestBase;
import de.jplag.exceptions.ExitException;
import de.jplag.merging.MergingOptions;
import de.jplag.reporting.reportobject.model.Version;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

class ReportObjectFactoryTest extends TestBase {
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
        JPlagResult result = runJPlag(BASECODE, it -> it.withBaseCodeSubmissionDirectory(new File(BASE_PATH, BASECODE_BASE)));
        File testResult = File.createTempFile("result", ".jplag");

        ReportObjectFactory reportObjectFactory = new ReportObjectFactory(testResult);
        reportObjectFactory.createAndSaveReport(result);

        assertNotNull(result);
        assertTrue(isArchive(testResult));
    }

    @Test
    void exportsExactTilesAroundAnUnmatchedGap(@TempDir Path directory) throws ExitException, IOException {
        var result = runJPlag("merging", options -> options.withMergingOptions(new MergingOptions(true, 1, 10, 0)));
        Path archive = directory.resolve("merged.jplag");
        new ReportObjectFactory(archive.toFile()).createAndSaveReport(result);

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
    private static boolean isArchive(File file) throws IOException {
        int fileSignature = 0;
        try (RandomAccessFile randomAccessFile = new RandomAccessFile(file, "r")) {
            fileSignature = randomAccessFile.readInt();
        }
        return fileSignature == 0x504B0304 || fileSignature == 0x504B0506 || fileSignature == 0x504B0708;
    }

}
