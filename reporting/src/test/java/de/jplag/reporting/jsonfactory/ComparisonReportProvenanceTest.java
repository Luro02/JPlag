package de.jplag.reporting.jsonfactory;

import static de.jplag.reporting.jsonfactory.ReportWriterTestSupport.createMockSubmission;
import static de.jplag.reporting.jsonfactory.ReportWriterTestSupport.createMockToken;
import static de.jplag.reporting.jsonfactory.ReportWriterTestSupport.writeComparisonReport;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import de.jplag.Match;

class ComparisonReportProvenanceTest {

    @Test
    void comparisonKeepsEmptyTransformationLists() {
        var first = createMockSubmission("first", List.of(createMockToken(1, 1, 10)));
        var second = createMockSubmission("second", List.of(createMockToken(1, 1, 10)));

        var match = writeComparisonReport(first, second, new Match(0, 0, 1, 1)).matches().getFirst();

        assertTrue(match.transformationsInFirst().isEmpty());
        assertTrue(match.transformationsInSecond().isEmpty());
    }
}
