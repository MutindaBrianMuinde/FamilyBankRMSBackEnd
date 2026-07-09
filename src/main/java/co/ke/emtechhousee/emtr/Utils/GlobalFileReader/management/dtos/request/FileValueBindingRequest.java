package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FileValueBindingRequest {
    private Long id;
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
    /** FIXED_POSITION (default) | IDENTIFIER_ANCHORED */
    private String extractionMode;

    // ── IDENTIFIER_ANCHORED fields ─────────────────────────────────────────
    private Integer identifierColumn;
    /** CONTAINS | STARTS_WITH | EQUALS | REGEX */
    private String identifierMatchType;
    private String identifierValue;
    /** SAME_CELL_AFTER_MARKER | COLUMN_ON_SAME_ROW */
    private String valueExtractionType;
    private Integer valueColumn;
    /** GLOBAL | BLOCK_SCOPED */
    private String scopeMode;
}
