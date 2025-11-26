package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder;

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

    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Boolean enabled = false;

    @OneToOne(cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @JoinColumn(name = "opening_balance_rule_id", foreignKey = @ForeignKey(name = "fk_balance_config_opening_rule"))
    @Cache(usage = CacheConcurrencyStrategy.READ_WRITE)
    private BalanceRule openingBalanceRule;

    @OneToOne(cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @JoinColumn(name = "closing_balance_rule_id", foreignKey = @ForeignKey(name = "fk_balance_config_closing_rule"))
    @Cache(usage = CacheConcurrencyStrategy.READ_WRITE)
    private BalanceRule closingBalanceRule;

    @Version
    private Long version;
}