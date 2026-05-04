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