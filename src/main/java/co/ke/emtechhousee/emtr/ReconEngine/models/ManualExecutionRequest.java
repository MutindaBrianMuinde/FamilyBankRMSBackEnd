package co.ke.emtechhousee.emtr.ReconEngine.models;

import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.Date;
import java.util.List;

@Entity
@Table(name = "manual_match_requests")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ManualExecutionRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "gl_maintenance_id", nullable = false)
    private GlMaintenance glMaintenance;

    private Date reconDate;

    @Enumerated(EnumType.STRING)
    private ActionType action;

    @Enumerated(EnumType.STRING)
    private ManualMatchStatus status;
    private String reason;
    private String createdBy;
    private Date createdAt;
    private String reviewedBy;
    private Date reviewedAt;
    @Column(length = 1000)
    private String reviewComments;

    // Calculated totals for easy review
    private BigDecimal coreTotal;
    private BigDecimal thirdPartyTotal;
    private BigDecimal variance;
    private BigDecimal tolerance;

    @Enumerated(EnumType.STRING)
    private MatchingType matchingType;
    private Integer coreTransactionsCount;
    private Integer thirdPartyTransactionsCount;

    @OneToMany(mappedBy = "manualMatchRequest", cascade = CascadeType.ALL, fetch = FetchType.LAZY)
    private List<ManualExecutionTransaction> transactions;

    @PrePersist
    protected void onCreate() {
        createdAt =new Date();
        if (status == null) {
            status = ManualMatchStatus.PENDING_APPROVAL;
        }
        if (action == null) {
            action = ActionType.MATCH;
        }
    }


    public enum ManualMatchStatus {
            PENDING_APPROVAL,
        APPROVED,
        REJECTED,
        EXECUTED
    }

    public enum MatchingType {
        CORE_TO_CORE,
        TP_TO_TP,
        CROSS_SOURCE,
        MIXED
    }

    public enum ActionType {MATCH, UNMATCH, VERIFY, UNVERIFY}
}
