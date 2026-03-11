package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder;

import com.fasterxml.jackson.annotation.JsonBackReference;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.Cache;
import org.hibernate.annotations.CacheConcurrencyStrategy;

import java.io.Serializable;

/**
 * Transaction filter for CALCULATED balance source.
 * Uses the same LINE_IDENTIFIER_TYPES architecture as Step 2 line filtering:
 *   type + applyTo + columnIndex for targeting, action for include/exclude.
 */
@Entity
@Table(name = "balance_transaction_filter", indexes = {
        @Index(name = "idx_transaction_filter_rule", columnList = "balance_rule_id"),
        @Index(name = "idx_transaction_filter_priority", columnList = "balance_rule_id,priority")
})
@Cache(usage = CacheConcurrencyStrategy.READ_WRITE)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TransactionFilter implements Serializable {

    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * Filter type from LINE_IDENTIFIER_TYPES:
     * starts_with, ends_with, contains, equals, matches (regex),
     * is_empty, length_greater, length_less, length_equals
     */
    @Column(name = "type", nullable = false, length = 50)
    private String type;

    /**
     * Match value. For regex type ("matches"), this holds the regex pattern.
     */
    @Column(name = "value", columnDefinition = "TEXT")
    private String value;

    /**
     * Apply filter to: "entire_line" or "column"
     */
    @Column(name = "apply_to", nullable = false, length = 20)
    private String applyTo = "entire_line";

    /**
     * Zero-based column index (required when applyTo = "column")
     */
    @Column(name = "column_index")
    private Integer columnIndex;

    /**
     * Filter action: "INCLUDE" (keep matching rows) or "EXCLUDE" (remove matching rows)
     */
    @Column(name = "action", nullable = false, length = 20)
    private String action = "INCLUDE";

    /**
     * Regex flags e.g. "gi" (only when type = "matches")
     */
    @Column(name = "regex_flags", length = 10)
    private String regexFlags;

    /**
     * Regex capture group index (only when type = "matches")
     */
    @Column(name = "capture_group")
    private Integer captureGroup;

    @Column(name = "negate", nullable = false)
    private Boolean negate = false;

    @Column(name = "enabled", nullable = false)
    private Boolean enabled = true;

    @Column(name = "priority", nullable = false)
    private Integer priority;

    @Column(name = "logic_operator", length = 10, nullable = false)
    private String logicOperator = "AND";

    @Column(name = "case_sensitive", nullable = false)
    private Boolean caseSensitive = false;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "balance_rule_id", foreignKey = @ForeignKey(name = "fk_transaction_filter_balance_rule"))
    @JsonBackReference("balanceRule-transactionFilters")
    private BalanceRule balanceRule;

    @Version
    private Long version;
}
