package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Runtime configuration for file-level value extraction.
 * Extracts a value from a specific location in the raw file and
 * injects it into every TransactionRecord's target field.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FileValueBindingInfo {
    private String targetField;
    private Integer sourceRow;
    private Integer sourceColIndex;
    private Integer sourceStartPosition;
    private Integer sourceEndPosition;
    private String regexPattern;
    private Integer regexGroup;
    private String header;
    private Boolean enabled;

    // ── Extraction mode ────────────────────────────────────────────────────
    private String extractionMode;     // FIXED_POSITION | IDENTIFIER_ANCHORED
    private Integer identifierColumn;  // null = entire line
    private String identifierMatchType; // CONTAINS | STARTS_WITH | EQUALS | REGEX
    private String identifierValue;
    private String valueExtractionType; // SAME_CELL_AFTER_MARKER | COLUMN_ON_SAME_ROW
    private Integer valueColumn;
    private String scopeMode;          // GLOBAL | BLOCK_SCOPED
}
