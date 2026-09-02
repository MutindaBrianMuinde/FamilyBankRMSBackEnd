package co.ke.emtechhousee.emtr.ReconEngine.models;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.util.Date;


@Entity
@Table(
        name = "credit_amortization_tracker",
        indexes = @Index(
                name = "idx_amortization_tracker_status",
                columnList = "transaction_id, status"
        )
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CreditAmortizationTracker {
    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "tracker_seq")
    @SequenceGenerator(name = "tracker_seq", sequenceName = "tracker_seq", allocationSize = 50)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "transaction_id", nullable = false,
            foreignKey = @ForeignKey(
                    name = "fk_tracker_transaction",
                    foreignKeyDefinition = "FOREIGN KEY (transaction_id) REFERENCES transactions(id) ON DELETE CASCADE"
            ))
    private Transactions transaction;



    private String status;

    @Temporal(TemporalType.DATE)
    private Date reconDate;

    private BigDecimal tranAmount;

    private BigDecimal previousAmount;

    @Temporal(TemporalType.DATE)
    private Date firstSeenDate;

    @Temporal(TemporalType.DATE)
    private Date lastSeenDate;

    @Builder.Default
    private Integer counter = 1;

}
