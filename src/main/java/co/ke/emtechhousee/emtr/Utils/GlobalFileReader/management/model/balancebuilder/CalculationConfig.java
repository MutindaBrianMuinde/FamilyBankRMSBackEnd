package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.BalanceOperation;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.OpeningBalanceSource;
import io.hypersistence.utils.hibernate.type.json.JsonType;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import lombok.*;
import org.hibernate.annotations.Type;

import java.io.Serializable;
import java.math.BigDecimal;
import java.util.Map;

/**
 * Configuration for CALCULATED balance source type.
 * Stores all settings for calculating closing balance from opening balance + transactions.
 * 
 * Note: This is stored as JSONB in PostgreSQL for flexibility.
 * If using direct mapping, create calculation_config table with one-to-one relationship.
 */
@Embeddable
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CalculationConfig implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * Whether to use opening balance in calculation
     */
    @Column(name = "use_opening_balance")
    private Boolean useOpeningBalance = true;

    /**
     * Source of opening balance: opening_rule, static_value, or query
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "opening_balance_source", length = 50)
    private OpeningBalanceSource openingBalanceSource = OpeningBalanceSource.OPENING_RULE;

    /**
     * Static opening balance value (required when openingBalanceSource = STATIC_VALUE)
     */
    @Column(name = "static_opening_value", precision = 19, scale = 4)
    private BigDecimal staticOpeningValue;

    /**
     * Separate query for opening balance (required when openingBalanceSource = QUERY)
     * Stored as JSON with fields: query, parameters
     */
    @Column(name = "opening_balance_query", columnDefinition = "TEXT")
    private String openingBalanceQuery;

    /**
     * Parameters for opening balance query stored as JSONB map
     * Example: {"date": "${currentDate - 1}", "account": "${columnMapping.CUSTOMER_ACCOUNT}"}
     * Manual SQL: ALTER TABLE balance_rules ADD COLUMN opening_balance_query_parameters jsonb;
     */
    @Type(JsonType.class)
    @Column(name = "opening_balance_query_parameters", columnDefinition = "jsonb")
    private Map<String, String> openingBalanceQueryParameters;

    /**
     * Whether to filter transactions before calculation
     */
    @Column(name = "apply_transaction_filtering")
    private Boolean applyTransactionFiltering = false;

    /**
     * How to identify debits vs credits:
     *   "use_step2_config" - Reuse trantypeFilter rules from the overall GFR config (Step 2)
     *   "custom" - Use customTranTypeConfig specific to this balance calculation
     */
    @Column(name = "tran_type_source", length = 50)
    private String tranTypeSource = "use_step2_config";

    /**
     * Custom debit/credit identification rules (same structure as trantypeFilter).
     * Required when tranTypeSource = "custom".
     * Stored as JSONB with fields matching the trantypeFilter config structure.
     */
    @Type(JsonType.class)
    @Column(name = "custom_tran_type_config", columnDefinition = "jsonb")
    private Map<String, Object> customTranTypeConfig;

    /**
     * Filter logic: AND or OR
     */
    @Column(name = "filter_logic", length = 10)
    private String filterLogic = "AND";

    /**
     * Operation for debit transactions: ADD or SUBTRACT
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "debit_operation", length = 20)
    private BalanceOperation debitOperation = BalanceOperation.SUBTRACT;

    /**
     * Operation for credit transactions: ADD or SUBTRACT
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "credit_operation", length = 20)
    private BalanceOperation creditOperation = BalanceOperation.ADD;

    /**
     * Include all transactions if filtering is disabled
     */
    @Column(name = "include_all_transactions")
    private Boolean includeAllTransactions = true;
}
