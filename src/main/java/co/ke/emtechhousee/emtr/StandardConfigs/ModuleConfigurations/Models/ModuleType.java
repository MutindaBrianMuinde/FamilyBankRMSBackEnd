package co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models;

import co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.Model.ReconStatus;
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


    public void addReconStatus(ReconStatus reconStatus) {
        this.reconStatuses.add(reconStatus);
        reconStatus.setModuleType(this);
    }

    public void removeReconStatus(ReconStatus reconStatus) {
        this.reconStatuses.remove(reconStatus);
        reconStatus.setModuleType(null);
    }

}
