package de.jplag.reporting.jsonfactory;

import static de.jplag.reporting.jsonfactory.ReportWriterTestSupport.createMockSubmission;
import static de.jplag.reporting.jsonfactory.ReportWriterTestSupport.createMockToken;
import static de.jplag.reporting.jsonfactory.ReportWriterTestSupport.writeComparisonReport;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import de.jplag.Match;

class ComparisonReportProvenanceTest {

    @Test
    void matchWithoutNormalizationAnalysisIsNotIncomplete() {
        var first = createMockSubmission("first", List.of(createMockToken(1, 1, 10)));
        var second = createMockSubmission("second", List.of(createMockToken(1, 1, 10)));

        var match = writeComparisonReport(first, second, new Match(0, 0, 1, 1, List.of(new Match.Tile(0, 0, 1)))).matches().getFirst();

        assertTrue(match.normalizations().isEmpty());
        assertFalse(match.attributionIncomplete());
    }
}
