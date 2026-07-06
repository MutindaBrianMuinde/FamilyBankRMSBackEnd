package co.ke.emtechhousee.emtr.ReconEngine.branchhandler.models;


import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;
import java.util.List;

@Entity
@NoArgsConstructor
@AllArgsConstructor
@Getter
@Setter
@Table(name = "recon_branches")
public class ReconBranches {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "name", nullable = false, length = 150)
    private String name;

    @Column(name = "branch_code", nullable = false, length = 50)
    private String branchCode;

    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(
            name = "branch_gl_maintenances",
            joinColumns = @JoinColumn(name = "recon_branch_id", foreignKey = @ForeignKey(name = "fk_branch_glmaintenance") ),
            inverseJoinColumns = @JoinColumn(name = "gl_maintenance_id", foreignKey = @ForeignKey(name = "fk_glmaintenance_branch") )
    )
    private List<GlMaintenance> glMaintenances;
    
    private String firstName;

    private String lastName;

    private String branchEmail;

    @CreationTimestamp
    private LocalDateTime creationTimeStamp;
    @UpdateTimestamp
    private LocalDateTime updatedTimeStamp;


}
