package co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models;

import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.models.MatchingConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.Model.ReconStatus;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Models.*;
import co.ke.emtechhousee.emtr.StandardConfigs.CurrencyConfigs.Models.*;
import com.fasterxml.jackson.annotation.JsonManagedReference;
import jakarta.persistence.*;
import lombok.Data;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;
import java.util.List;

@Entity
@Data
@Table(name = "module_type")
public class ModuleType {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String moduleName;
    private Boolean isThirdPartyCombinedFiles;
    private Boolean isCoreCombinedFiles;
    private Boolean hasManyToManyMatching;
    private Boolean glNumberMatchWithStatementAccount;
    private Boolean status = true;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "subsidiary_id", nullable = false, foreignKey = @ForeignKey(name = "fk_module_type_subsidiary"))
    private Subsidiary subsidiary;
    
    @Enumerated(EnumType.STRING)
    @Column(name = "recon_type", nullable = false, length = 50)
    private ReconType reconType;

    @Enumerated(EnumType.STRING)
    @Column(name = "process_type", nullable = false, length = 50)
    private ProcessType processType;

    @Column(name = "variance_check", nullable = false)
    private Boolean varianceCheck = true;

    @Column(name = "has_source_balance", nullable = false)
    private Boolean hasSourceBalance = true;

    @Column(name = "has_dest_balance", nullable = false)
    private Boolean hasDestBalance = true;

    @Column(name = "auto_posting", nullable = false)
    private Boolean autoPosting = false;

    @Column(name = "posting_file", nullable = false)
    private Boolean postingFile = false;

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

    @OneToOne(mappedBy = "moduleType", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private MatchingConfig matchingConfig;


    public void addReconStatus(ReconStatus reconStatus) {
        this.reconStatuses.add(reconStatus);
        reconStatus.setModuleType(this);
    }

    public void removeReconStatus(ReconStatus reconStatus) {
        this.reconStatuses.remove(reconStatus);
        reconStatus.setModuleType(null);
    }

    public enum ProcessType {
        SETTLEMENT,
        RECONCILIATION
    }

    public enum ReconType {
        MOBILE,
        NOSTROS,
        CARDS,
        IMTS,
        ATM,
        CONTROLLED
    }

}
