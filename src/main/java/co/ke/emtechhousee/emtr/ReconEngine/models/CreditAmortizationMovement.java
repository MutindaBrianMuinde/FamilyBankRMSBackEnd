package co.ke.emtechhousee.emtr.ReconEngine.models;

import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.util.Date;


@Entity
@Table(
        name = "credit_amortization_movement",
        indexes = {
                @Index(name = "idx_cam_debit_ref", columnList = "debit_ref"),
                @Index(name = "idx_cam_credit_ref", columnList = "credit_ref")
        }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CreditAmortizationMovement {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "credit_amortization_movement_seq")
    @SequenceGenerator(name = "credit_amortization_movement_seq", sequenceName = "credit_amortization_movement_seq", allocationSize = 50)
    private Long id;

    @Column(name = "credit_ref", length = 500)
    private String creditRef;

    @Column(name = "debit_ref", length = 500, nullable = false)
    private String debitRef;

    private BigDecimal appliedAmount;

    private BigDecimal previousAmount;
    private BigDecimal pendingAmount;

    @Temporal(TemporalType.DATE)
    private Date movementDate;


    private Long sessionId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "gl_maintenance_id", foreignKey = @ForeignKey(name = "fk_cam_gl_maintenance"))
    private GlMaintenance glMaintenance;
}
