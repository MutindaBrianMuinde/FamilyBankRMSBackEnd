package co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.ATM.Utils.config;

import lombok.*;
import javax.persistence.*;

/**
 * Represents a single query component that can be combined with others.
 * Each component defines: table, aggregation, column, and WHERE conditions.
 * Multiple components can be linked to form complex queries like (A - B + C).
 */
@Entity
@Table(name = "mc_query_component")
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Getter
@Setter
public class McQueryComponent {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * Unique code to identify this component (e.g., "MASTERSETREPORT_POS_PURCHASE_KE_USD")
     */
    @Column(name = "component_code", nullable = false, unique = true)
    private String componentCode;

    /**
     * Human-readable description
     */
    private String description;

    // ===== TABLE SELECTION =====
    /**
     * The source table name (e.g., "mastersetreport", "mastersetpos", "masterset_atm_transactions")
     * Maps to table_name column
     */
    @Column(name = "table_name", nullable = false)
    private String tableName;

    /**
     * Also maps to source_table column (for backward compatibility with DB schema)
     */
    @Column(name = "source_table")
    private String sourceTable;

    // ===== AGGREGATION =====
    /**
     * Aggregation function: SUM, COUNT, AVG, MAX, MIN
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "aggregation_type")
    private AggregationType aggregationType;

    /**
     * The column to aggregate (e.g., "amount", "trans_fee", "settl_amount", "ab", "ad")
     */
    @Column(name = "aggregation_field") // align with current DB column name
    private String aggregationColumn;

    /**
     * Special transformation to apply before aggregation.
     * Examples:
     *   - NONE: just use column as-is
     *   - CAST_REPLACE_COMMA: CAST(REPLACE(column, ',', '') AS DOUBLE)
     *   - ABS: ABS(column)
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "column_transform")
    private ColumnTransform columnTransform;

    // ===== WHERE CONDITIONS (stored as JSON or simple key-value) =====
    /**
     * JSON array of conditions, e.g.:
     * [
     *   {"column": "telcom", "operator": "=", "value": "POS"},
     *   {"column": "mystatus", "operator": "=", "value": "PURCHASE"},
     *   {"column": "country", "operator": "IN", "value": ["KENYA", "KENYA ECOM"]},
     *   {"column": "recon_currency_code", "operator": "=", "value": "840-USD"},
     *   {"column": "recon_date", "operator": "=", "value": ":recon_date"}
     * ]
     */
    @Lob
    @Column(name = "where_conditions_json")
    private String whereConditionsJson;

    // ===== MULTIPLIER (for cases like * 0.02) =====
    /**
     * Optional multiplier to apply to the result (e.g., 0.02 for 2%)
     */
    @Column(name = "multiplier")
    private Double multiplier;

    // ===== METADATA =====
    @Column(name = "active")
    private Boolean active = true;

    /**
     * Optional grouping for UI organization
     */
    @Column(name = "group_name")
    private String groupName;

    // ===== ENUMS =====
    public enum AggregationType {
        SUM, COUNT, AVG, MAX, MIN, NONE
    }

    public enum ColumnTransform {
        NONE,                    // Use column as-is
        CAST_REPLACE_COMMA,      // CAST(REPLACE(column, ',', '') AS DOUBLE)
        ABS,                     // ABS(column)
        CAST_DOUBLE,             // CAST(column AS DOUBLE)
        COALESCE_ZERO            // COALESCE(column, 0)
    }
}
