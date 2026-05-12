package co.ke.emtechhousee.emtr.Utils.ReconMgt.Models;


import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleSession;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Enum.ReconMgtStatus;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.*;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Instant;
import java.util.Date;
import java.util.List;

@AllArgsConstructor
@NoArgsConstructor
@Getter
@Setter
@Entity
@Table
@Builder
public class ReconMgt {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Temporal(TemporalType.DATE)
    private Long aging;
    @Builder.Default
    private String initiatedBy = initUser();
    @Temporal(TemporalType.DATE)
    @Column(nullable = false)
    private Date reconDate;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "session_id", nullable = true, foreignKey = @ForeignKey(name = "fk_recon_mgt_session"))
    private ModuleSession session;
    @Enumerated(EnumType.STRING)
    private ReconMgtStatus status;
    @ManyToOne
    @JoinColumn(name = "module_type_id")
    @JsonIgnore
    private ModuleType moduleType;
    @Enumerated(EnumType.STRING)
    private ModuleType.ProcessType processType;
    private Instant startTime;
    private Instant endTime;
    @Column(name = "processing_time_seconds")
    private Long processingTimeSeconds;

    private String summaryMessage;
    @Builder.Default
    private Long retryCount = 0L;
    @OneToMany(mappedBy = "reconMgt", cascade = CascadeType.ALL)
    private List<GLReconMgt> glReconMgts;
    private Long glCount;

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