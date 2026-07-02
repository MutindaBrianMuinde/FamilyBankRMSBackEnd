package co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.ATM.Utils.config;

import lombok.*;
import javax.persistence.*;

/**
 * Defines a composite query that combines multiple McQueryComponent entries.
 * This allows building complex queries like: (ComponentA - ComponentB + ComponentC)
 *
 * The formula field defines how components are combined using their codes:
 * Examples:
 *   - Simple: "COMP_A"
 *   - Subtraction: "COMP_A - COMP_B"
 *   - Complex: "(COMP_A + COMP_B) - (COMP_C + COMP_D)"
 *   - With COALESCE: "COALESCE(COMP_A, 0) - COALESCE(COMP_B, 0)"
 */
@Entity
@Table(name = "mc_query_template")
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Getter
@Setter
public class McQueryTemplate {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * Unique template code (e.g., "KE_INTERCHANGE_ACCOUNT_FORMULA")
     */
    @Column(name = "template_code", nullable = false, unique = true)
    private String templateCode;

    /**
     * Human-readable description
     */
    private String description;

    /**
     * The formula combining component codes with operators.
     * Uses component_code references.
     * Examples:
     *   - "MASTERSETREPORT_POS_PURCHASE_KE_USD"  (single component)
     *   - "COMP_A - COMP_B - COMP_C"              (subtraction chain)
     *   - "(COMP_A + COMP_B) - COMP_C"            (grouped)
     *
     * Supported operators: +, -, *, /
     * Supports parentheses for grouping
     * COALESCE is applied automatically to each component result
     */
    @Column(name = "formula", length = 2000)
    private String formula;

    /**
     * Whether to wrap final result in ABS()
     */
    @Column(name = "apply_abs")
    private Boolean applyAbs = true;

    /**
     * Whether to wrap final result in COALESCE(..., 0)
     */
    @Column(name = "apply_coalesce")
    private Boolean applyCoalesce = true;

    /**
     * Output alias name (default: "amount")
     */
    @Column(name = "output_alias")
    private String outputAlias = "amount";

    // ===== METADATA =====
    @Column(name = "active")
    private Boolean active = true;

    /**
     * Optional grouping for UI organization
     */
    @Column(name = "group_name")
    private String groupName;

    /**
     * The generated SQL query (cached for performance, regenerated when components change)
     */
    @Lob
    @Column(name = "generated_sql")
    private String generatedSql;

    /**
     * Timestamp of last SQL generation
     */
    @Column(name = "sql_generated_at")
    private java.time.LocalDateTime sqlGeneratedAt;
}
