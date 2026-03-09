package co.ke.emtechhousee.emtr.Utils.ReconMgt;


import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleSession;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.persistence.*;
import lombok.*;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Instant;
import java.util.Date;

@AllArgsConstructor
@NoArgsConstructor
@Getter
@Setter
@Entity
@Table
@Builder
@ToString

public class ReconMgt {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Temporal(TemporalType.DATE)
    private Long aging;
    @Builder.Default
    private String initiatedBy = initUser();
    @Temporal(TemporalType.DATE)
    private Date reconDate;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "session_id", nullable = true,
            foreignKey = @ForeignKey(name = "fk_recon_mgt_session"))
    private ModuleSession session;
    @Enumerated(EnumType.STRING)
    private ReconMgtStatus status;
    @ManyToOne
    @JoinColumn(name = "module_type_id")
    @JsonIgnore

    private ModuleType moduleType;
    @ManyToOne
    @JoinColumn(name = "gl_maintenance_id")
    private GlMaintenance glMaintenance;
    private Instant startTime;
    private Instant endTime;
    @Column(name = "processing_time_seconds")
    private Long processingTimeSeconds;
    private Long totalRecords;
    private Long manualMatched;
    private Long totalMatches;
    private Long totalNonMatched;
    private String summaryMessage;
    @Builder.Default
    private Long retryCount = 0L;
    private String glAccount;
    @Temporal(TemporalType.DATE)
    private Date startDate;
    @Temporal(TemporalType.DATE)
    private Date endDate;
    @Builder.Default
    @Temporal(TemporalType.DATE)
    private Date createdAt = new Date();


    private static String initUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null) {
            return authentication.getName();
        }
        return null;
    }

    @PrePersist
    public void prePersist() {
        if (retryCount == null) {
            retryCount = 0L;
        }
    }


}