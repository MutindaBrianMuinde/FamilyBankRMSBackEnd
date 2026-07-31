package co.ke.emtechhousee.emtr.StandardConfigs.rollbackconfigs.Models;

import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.rollbackconfigs.enums.RollBackType;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

//import javax.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "global_rollback_requests")
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class GlobalRollbackRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

//    //    @Column(nullable = false)
//    @ElementCollection
//    private List<Long> glMaintenanceId;

    @ManyToOne
    private ModuleType moduleType;

    @Column(nullable = false)
    private LocalDate reconDate;

    private LocalDate startDate;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String reason;

    private String requestedBy;
    @Builder.Default
    @Column(nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private RequestStatus requestStatus = RequestStatus.PENDING_APPROVAL;

    private String verifiedBy;

    private LocalDateTime verifiedAt;

    @Column(columnDefinition = "TEXT")
    private String verifierRemarks;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ProcessingStatus processingStatus = ProcessingStatus.PENDING;

    private String processedBy;

    private LocalDateTime processedAt;

    private LocalDate lastRollBackDate;

    private String lastRollbackrequestDateModuleId;

    private Long sessionId;

    @Enumerated(EnumType.STRING)
    private RollBackType rollBackType;

    @Column(columnDefinition = "TEXT")
    private String processingLog;
}