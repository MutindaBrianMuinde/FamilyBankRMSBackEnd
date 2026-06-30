package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model;

import com.fasterxml.jackson.annotation.JsonBackReference;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Entity representing a file-level value binding configuration.
 * 
 * A file value binding extracts a value from a specific location in the raw file
 * (e.g., a header row) and injects it into every TransactionRecord parsed from that file.
 * 
 * This is different from column mappings which extract per-row values.
 */
@Entity
@Table(name = "gfr_file_value_bindings")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GFRFileValueBinding {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * The target field on TransactionRecord where the extracted value will be placed.
     * e.g., "columnF", "channel", "refNum", etc.
     */
    @Column(nullable = false)
    private String targetField;

    /**
     * The row index (0-based) in the raw file from which to extract the value.
     * e.g., 0 = first row (often a header), 1 = second row, etc.
     */
    @Column(nullable = true)
    private Integer sourceRow;

    /**
     * The column index (0-based) to extract from when using delimited parsing.
     * Null if using position-based extraction.
     */
    private Integer sourceColIndex;

    /**
     * Start character position (0-based, inclusive) for fixed-width extraction.
     * Null if using column-index-based extraction.
     */
    private Integer sourceStartPosition;

    /**
     * End character position (0-based, exclusive) for fixed-width extraction.
     * Null if using column-index-based extraction.
     */
    private Integer sourceEndPosition;

    /**
     * Optional regex pattern to apply to the extracted value.
     * If set, the regex is applied and the capture group is used.
     */
    private String regexPattern;

    /**
     * Regex capture group to use (default 0 = entire match).
     */
    private Integer regexGroup;

    /**
     * Human-readable header/display name for this binding, shown as the column header in preview.
     * Equivalent to the "header" field on column mappings.
     */
    private String header;

    /**
     * Extraction mode: FIXED_POSITION (row+col) or IDENTIFIER_ANCHORED (search by marker).
     * Default is FIXED_POSITION for backward compatibility.
     */
    @Column(length = 30)
    private String extractionMode = "FIXED_POSITION";

    // ── IDENTIFIER_ANCHORED fields ────────────────────────────────────────

    /** Column to search for the identifier marker. Null = search entire line. */
    private Integer identifierColumn;

    /** Match type: CONTAINS | STARTS_WITH | EQUALS | REGEX */
    @Column(length = 20)
    private String identifierMatchType;

    /** The marker text (e.g. "File Name::") to locate the row. */
    @Column(length = 500)
    private String identifierValue;

    /**
     * How to extract the value once the identifier row is found:
     * SAME_CELL_AFTER_MARKER — strip the identifier prefix from the same cell.
     * COLUMN_ON_SAME_ROW     — read valueColumn on the same row.
     */
    @Column(length = 30)
    private String valueExtractionType;

    /** Column index to read when valueExtractionType = COLUMN_ON_SAME_ROW. */
    private Integer valueColumn;

    /**
     * Scope for IDENTIFIER_ANCHORED mode:
     * GLOBAL       — first match stamps all transactions.
     * BLOCK_SCOPED — each match stamps subsequent transactions until the next match.
     */
    @Column(length = 20)
    private String scopeMode;

    /**
     * Whether this binding is active.
     */
    @Column(nullable = false)
    private Boolean enabled = true;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "filetype_config_id", nullable = false)
    @JsonBackReference("filetypeConfig-fileValueBindings")
    private GFRFiletypeConfig filetypeConfig;
}
