package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.BalanceConfig;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.rrnbuilder.ReferencePipeline;
import com.fasterxml.jackson.annotation.JsonManagedReference;
import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "gfr_filetypes_config")
@Data
@NoArgsConstructor
public class GFRFiletypeConfig {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(insertable = false, updatable = false)
    private Long id;
    private Long glMaintenanceId;
    private Long fileConfigId;
    private String configName;
    private String delimiter;
    private Integer skipLines;
    private Integer sheetIndex;
    private Integer totalColumns;
    private String amountFormat; // Add this field

    private String customDelimiter;
    private String parsingMethod; // 1. delimited, 2. fixed_width, 3. xml

    /**
     * Comma-separated list of sheet indexes to read transaction data from.
     * e.g. "0" (single sheet), "0,1,2" (multi-sheet).
     * Null means fall back to legacy sheetIndex field.
     */
    @Column(name = "data_sheet_indexes", nullable = true, length = 500)
    private String dataSheetIndexes;

    // XML-specific fields
    private String recordPath;  // e.g., "Document.BkToCstmrStmt.Stmt.Ntry"
    private String namespace;  // e.g., "http://www.example.com/schema"
    private Boolean useNamespace;  // whether to use namespace-aware parsing

    @OneToMany(mappedBy = "filetypeConfig", cascade = CascadeType.ALL, fetch = FetchType.EAGER, orphanRemoval = true)
    @JsonManagedReference("filetypeConfig-columns")
    private List<GFRFileColumnConfig> columns = new ArrayList<>();

    @OneToMany(mappedBy = "filetypeConfig", cascade = CascadeType.ALL, fetch = FetchType.EAGER, orphanRemoval = true)
    @JsonManagedReference("filetypeConfig-fileValueBindings")
    private List<GFRFileValueBinding> fileValueBindings = new ArrayList<>();

    @OneToMany(mappedBy = "filetypeConfig", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @JsonManagedReference("filetypeConfig-lineFilters")
    private List<LineFilterRule> lineFilters = new ArrayList<>();

    @OneToOne(mappedBy = "filetypeConfig", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @JsonManagedReference("filetypeConfig-trantypeFilter")
    private GFRTrantypeFilter trantypeFilter;

    @OneToOne(mappedBy = "filetypeConfig", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @JsonManagedReference("filetypeConfig-referencePipeline")
    private ReferencePipeline referencePipeline;

    @OneToOne(mappedBy = "filetypeConfig", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @JsonManagedReference("filetypeConfig-balanceConfig")
    private BalanceConfig balanceConfig;

    // Amount Computation: when enabled, adjusts the final transaction amount by adding/subtracting other columns
    @Column(name = "amount_computation_enabled", columnDefinition = "boolean default false")
    private Boolean amountComputationEnabled = false;

    @OneToMany(mappedBy = "filetypeConfig", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @JsonManagedReference("filetypeConfig-amountAdjustments")
    private List<AmountAdjustment> amountAdjustments = new ArrayList<>();

    // AI reading settings: when true, every file read goes through the AI vision model
    // using the saved column order instead of the classic parsers
    @Column(name = "always_use_ai_read", columnDefinition = "boolean default false")
    private Boolean alwaysUseAiRead = false;

    // AI-suggested parsing method for this file (DELIMITED / REGEX / AI) with its reason
    @Column(name = "ai_parsing_suggestion", length = 50)
    private String aiParsingSuggestion;

    @Column(name = "ai_parsing_suggestion_reason", length = 2000)
    private String aiParsingSuggestionReason;

    /**
     * Module-specific rules the AI reader must follow on every AI read of this file type
     * (e.g. "skip rows where Status is PENDING", "period is MMM yyyy in column 1").
     * Saved from the AI mapping step; appended verbatim to the read prompt.
     */
    @Column(name = "ai_read_rules", length = 4000)
    private String aiReadRules;
}

