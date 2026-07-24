package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.GFRFiletypeConfig;
import com.fasterxml.jackson.annotation.JsonBackReference;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.Cache;
import org.hibernate.annotations.CacheConcurrencyStrategy;

import java.io.Serializable;


@Entity
@Table(name = "balance_config", indexes = {
        @Index(name = "idx_balance_config_enabled", columnList = "enabled")
})
@Cache(usage = CacheConcurrencyStrategy.READ_WRITE)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class BalanceConfig implements Serializable {

    @Id
    private Long id;

    @Column(nullable = false)
    private Boolean enabled = false;

    /**
     * Sheet index to use for balance extraction when balances are on a different
     * sheet from transaction data. Null means use the same sheet(s) as data.
     */
    @Column(name = "balance_sheet_index", nullable = true, columnDefinition = "INTEGER DEFAULT 0")
    private Integer balanceSheetIndex;

    /**
     * When true, extracts a list of balances from a tabular sheet (each row = one balance entry
     * with an identifier, opening balance, and closing balance columns).
     * Mutually exclusive with single-balance extraction (openingBalanceRule/closingBalanceRule).
     * Default: false (backward compatible — uses single-balance mode).
     */
    @Column(name = "multi_balance_mode", nullable = false, columnDefinition = "BOOLEAN DEFAULT FALSE")
    @Builder.Default
    private Boolean multiBalanceMode = false;

    /** Column index (0-based) containing the identifier/code for each balance row. */
    @Column(name = "multi_balance_identifier_col")
    private Integer multiBalanceIdentifierCol;

    /** Column index (0-based) containing the opening balance value. Nullable if only closing is needed. */
    @Column(name = "multi_balance_opening_col")
    private Integer multiBalanceOpeningCol;

    /** Column index (0-based) containing the closing balance value. Nullable if only opening is needed. */
    @Column(name = "multi_balance_closing_col")
    private Integer multiBalanceClosingCol;

    /** Number of header rows to skip (default 0). */
    @Column(name = "multi_balance_skip_header_rows", columnDefinition = "INTEGER DEFAULT 0")
    @Builder.Default
    private Integer multiBalanceSkipHeaderRows = 0;

    /**
     * When true, balance extraction uses the full transaction line filters (from Step 2)
     * instead of only preprocessing filters (skip_header/skip_footer).
     * This allows extracting balances from the same filtered dataset as transactions.
     * Default: false (backward compatible — only preprocessing filters applied to balance lines)
     */
    @Column(name = "use_transaction_filters", columnDefinition = "boolean default false")
    private Boolean useTransactionFilters = false;

    @OneToOne(cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @JoinColumn(name = "opening_balance_rule_id", foreignKey = @ForeignKey(name = "fk_balance_config_opening_rule"))
    @Cache(usage = CacheConcurrencyStrategy.READ_WRITE)
    private BalanceRule openingBalanceRule;

    @OneToOne(cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @JoinColumn(name = "closing_balance_rule_id", foreignKey = @ForeignKey(name = "fk_balance_config_closing_rule"))
    @Cache(usage = CacheConcurrencyStrategy.READ_WRITE)
    private BalanceRule closingBalanceRule;

    @OneToOne
    @MapsId
    @JoinColumn(name = "id")
    @JsonBackReference("filetypeConfig-balanceConfig")
    private GFRFiletypeConfig filetypeConfig;
}