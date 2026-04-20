package co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.Models;

import co.ke.emtechhousee.emtr.ReconEngine.dtos.OutstandingTracker;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.DTO.GlResponse;
import co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.enums.RollBackType;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

//import javax.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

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

    @Column(nullable = false, columnDefinition = "TEXT")
    private String reason;

    private String requestedBy;

    @Column(nullable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private RequestStatus requestStatus = RequestStatus.PENDING_APPROVAL;

    private String verifiedBy;

    private LocalDateTime verifiedAt;

    @Column(columnDefinition = "TEXT")
    private String verifierRemarks;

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