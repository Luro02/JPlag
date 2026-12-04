package de.jplag.reporting.reportobject.model;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import de.jplag.analysis.SourceRegion;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * One token in an archived stream.
 * @param index the zero-based position in a comparison stream, or {@code null} if implied by the array order
 * @param type the language's token type name
 * @param region the span in an archived source file, or {@code null} if unavailable
 * @param fileEnd whether the token marks the end of a file
 * @param correspondenceKey the opaque key shared by corresponding tokens of this submission
 * @param transformations names attributed to the token, or {@code null} for a comparison stream that omits attribution
 */
public record ReportToken(@JsonInclude(JsonInclude.Include.NON_NULL) Integer index, String type, Region region, boolean fileEnd,
        int correspondenceKey, @JsonInclude(JsonInclude.Include.NON_NULL) List<String> transformations) {

    /** A span in an archived file, with one-based coordinates and an exclusive end. */
    public record Region(String file, int startLine, int startColumn, int endLine, int endColumn) {
        /**
         * @param source the original span, or {@code null} if the token has no source location
         * @param archivedFiles original source paths mapped to their report-relative paths
         * @return the archived span, or {@code null} if the archive has no corresponding source
         */
        public static Region from(SourceRegion source, Map<Path, String> archivedFiles) {
            String file = source == null ? null : archivedFiles.get(source.file());
            return file == null ? null : new Region(file, source.startLine(), source.startColumn(), source.endLine(), source.endColumn());
        }
    }
}
