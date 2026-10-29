package co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models;

import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.enums.ReconType;
import co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.Model.ReconStatus;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Models.Subsidiary;
import com.fasterxml.jackson.annotation.JsonManagedReference;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Getter
@Setter
@ToString(exclude = {"subsidiary", "glMaintenances", "reconStatuses"})
@EqualsAndHashCode(exclude = {"subsidiary", "glMaintenances", "reconStatuses"})
@Table(name = "module_type")
public class ModuleType {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String moduleName;
    private Boolean isThirdPartyCombinedFiles;
    private Boolean isCoreCombinedFiles;
    private Boolean hasManyToManyMatching;
    private Boolean hasManyToManyManualMatching = false;
    private Boolean byPassNormalMatching;
    private Boolean glNumberMatchWithStatementAccount;
    private Boolean hasSessions;
    private Boolean status = true;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "subsidiary_id", nullable = false, foreignKey = @ForeignKey(name = "fk_module_type_subsidiary"))
    private Subsidiary subsidiary;

    @Enumerated(EnumType.STRING)
    @Column(name = "recon_type", nullable = false, length = 50)
    private ReconType reconType;

    @Column(name = "credit_amortization_enabled", nullable = false, columnDefinition = "boolean default false")
    private Boolean creditAmortizationEnabled = false;

    @Column(name = "amortize_credits", nullable = false, columnDefinition = "boolean default false")
    private Boolean amortizeCredits = false;

    @OneToMany(mappedBy = "moduleType", fetch = FetchType.LAZY)
    private List<GlMaintenance> glMaintenances = new ArrayList<>();

    @Enumerated(EnumType.STRING)
    @Column(name = "process_type", nullable = false, length = 50)
    private ProcessType processType;

    @Column(name = "variance_check", nullable = false)
    private Boolean hasVarianceCheck = true;

    @Column(name = "auto_clean_duplicates", nullable = false, columnDefinition = "boolean default false")
    private Boolean autoCleanDuplicates = false;

    @Column(name = "auto_balance_matching", nullable = false, columnDefinition = "boolean default false")
    private Boolean autoBalanceMatching = false;

    @Column(name = "has_source_balance", nullable = false)
    private Boolean hasSourceBalance = true;

    @Column(name = "has_dest_balance", nullable = false)
    private Boolean hasDestBalance = true;

    @Column(name = "auto_posting", nullable = false)
    private Boolean autoPosting = false;

    @Column(name = "posting_file", nullable = false)
    private Boolean postingFile = false;

    @Column(name = "has_bridge_file", nullable = false)
    private Boolean hasBridgeFile = false;

    @Column(name = "open_manual_matching")
    private Boolean openManualMatching = false;

    @Column(name = "skip_balance_carry_forward")
    private Boolean skipBalanceCarryForward = false;

    private LocalDate lastRollBackDate;
    private Integer lastRollBackSessionId;

    private LocalDate lastRollBackVerificationDate;

    @Column(columnDefinition = "boolean default false")
    private Boolean postVarianceCheck;

    @Column(name = "scan_core_files", columnDefinition = "boolean default false")
    private Boolean scanCoreFiles = false;

    @CreationTimestamp
    private LocalDateTime createdAt;
    @UpdateTimestamp
    private LocalDateTime updatedAt;
    private String createdBy;
    private String updatedBy;
    private String deletedBy;


    @OneToMany(mappedBy = "moduleType", cascade = CascadeType.REMOVE)
    @JsonManagedReference
    private List<ReconStatus> reconStatuses;

    @OneToMany(mappedBy = "moduleType", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<ModuleSession> sessions = new ArrayList<>();


    public void addReconStatus(ReconStatus reconStatus) {
        this.reconStatuses.add(reconStatus);
        reconStatus.setModuleType(this);
    }

    public void removeReconStatus(ReconStatus reconStatus) {
        this.reconStatuses.remove(reconStatus);
        reconStatus.setModuleType(null);
    }

    public void addSession(ModuleSession session) {
        sessions.add(session);
        session.setModuleType(this);
    }

    public void removeSession(ModuleSession session) {
        sessions.remove(session);
        session.setModuleType(null);
    }


    public enum ProcessType {
        SETTLEMENT,
        RECONCILIATION
    }


    public void addGlMaintenance(GlMaintenance gl) {
        glMaintenances.add(gl);
        gl.setModuleType(this);
    }

    public void removeGlMaintenance(GlMaintenance gl) {
        glMaintenances.remove(gl);
        gl.setModuleType(null);
    }

}
