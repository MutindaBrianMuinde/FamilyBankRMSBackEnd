package co.ke.emtechhousee.emtr.ReconEngine.models;

import jakarta.persistence.*;
import lombok.*;

import java.util.Date;

@Entity
@Table(
        name = "new_transaction_outstanding_tracker",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_txn_status",
                columnNames = {"transaction_id", "status"}
        ),
        indexes = @Index(
                name = "idx_tracker_txn_status",
                columnList = "transaction_id, status"
        )
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class NewOutstandingTracker {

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
    private Date firstSeenDate;

    @Temporal(TemporalType.DATE)
    private Date lastSeenDate;

    private Long lastSeenSessionId;

    private Long firstSeenSessionId;

    @Builder.Default
    private Integer counter = 1;
}
