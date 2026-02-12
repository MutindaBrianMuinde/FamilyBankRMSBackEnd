package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.BalanceExtractionMethod;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.BalanceType;
import com.fasterxml.jackson.annotation.JsonManagedReference;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.IdentifierMatchType;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.StaticRowPosition;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.SearchDirection;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.ConditionLogic;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.Cache;
import org.hibernate.annotations.CacheConcurrencyStrategy;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "balance_rule", indexes = {
        @Index(name = "idx_balance_rule_type_enabled", columnList = "balance_type,enabled"),
        @Index(name = "idx_balance_rule_extraction_method", columnList = "extraction_method")
})
@Cache(usage = CacheConcurrencyStrategy.READ_WRITE)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class BalanceRule implements Serializable {

    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "balance_type", nullable = false, length = 20)
    private BalanceType balanceType;

    @Column(nullable = false)
    private Boolean enabled = false;

    @Enumerated(EnumType.STRING)
    @Column(name = "extraction_method", nullable = false, length = 30)
    private BalanceExtractionMethod extractionMethod;

    // RUNNING_BALANCE fields
    @Column(name = "balance_column_index")
    private Integer balanceColumnIndex;

    // STATIC_VALUE fields
    @Column(name = "static_column_index")
    private Integer staticColumnIndex;

    @Enumerated(EnumType.STRING)
    @Column(name = "static_row_position", length = 20)
    private StaticRowPosition staticRowPosition;

    @Column(name = "static_row_number")
    private Integer staticRowNumber;

    // ROW_IDENTIFIER fields
    @Column(name = "identifier_column_index")
    private Integer identifierColumnIndex;

    @Column(name = "identifier_value")
    private String identifierValue;

    @Enumerated(EnumType.STRING)
    @Column(name = "identifier_match_type", length = 20)
    private IdentifierMatchType identifierMatchType;

    @Column(name = "value_column_index")
    private Integer valueColumnIndex;

    // CALCULATION fields
    @Column(name = "calculation_expression", length = 500)
    private String calculationExpression;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(
            name = "balance_rule_calculation_columns",
            joinColumns = @JoinColumn(name = "balance_rule_id"),
            foreignKey = @ForeignKey(name = "fk_calc_columns_balance_rule")
    )
    @Column(name = "column_index")
    @OrderColumn(name = "column_order")
    @Cache(usage = CacheConcurrencyStrategy.READ_WRITE)
    private List<Integer> calculationColumns = new ArrayList<>();

    // REGEX_EXTRACTION fields
    @Column(name = "regex_pattern", length = 500)
    private String regexPattern;

    @Column(name = "regex_flags", length = 20)
    private String regexFlags;

    @Column(name = "regex_column_index")
    private Integer regexColumnIndex;

    @Column(name = "regex_capture_group")
    private Integer regexCaptureGroup;
    
    // XML_EXTRACTION fields
    @Column(name = "xml_record_path", length = 500)
    private String xmlRecordPath;  // e.g., "Document.BkToCstmrStmt.Stmt.Bal"
    
    @Column(name = "xml_value_path", length = 500)
    private String xmlValuePath;  // e.g., "Amt"
    
    @Column(name = "xml_condition_path", length = 500)
    private String xmlConditionPath;  // e.g., "Tp.CdOrPrtry.Cd"
    
    @Column(name = "xml_condition_value", length = 100)
    private String xmlConditionValue;  // e.g., "CLBD" for closing, "PRCD" for opening

    // Common fields
    @Column(name = "fallback_value")
    private Double fallbackValue;

    @Column(length = 500)
    private String description;

    // CONDITIONAL FILTERING (for RUNNING_BALANCE method)
    @Column(name = "use_conditional_filtering")
    private Boolean useConditionalFiltering = false;

    @Enumerated(EnumType.STRING)
    @Column(name = "search_direction", length = 10)
    private SearchDirection searchDirection;

    @Enumerated(EnumType.STRING)
    @Column(name = "condition_logic", length = 10)
    private ConditionLogic conditionLogic;

    @OneToMany(mappedBy = "balanceRule", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @Cache(usage = CacheConcurrencyStrategy.READ_WRITE)
    @OrderBy("id ASC")
    @JsonManagedReference("balanceRule-conditions")
    private List<BalanceCondition> conditions = new ArrayList<>();

    @Version
    private Long version;
}
