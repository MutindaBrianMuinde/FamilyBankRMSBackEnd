package co.ke.emtechhousee.emtr.Utils.ReconMgt.Models;

import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import jakarta.persistence.*;
import lombok.*;

@AllArgsConstructor
@NoArgsConstructor
@Getter
@Setter
@Entity
@Builder
@ToString
@Table(name = "gl_recon_mgt")
public class GLReconMgt {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "recon_mgt_id")
    private ReconMgt reconMgt;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "gl_maintenance_id")
    private GlMaintenance glMaintenance;
    private Long totalRecords;
    private Long manualMatched;
    private Long totalMatches;
    private Long totalNonMatched;
    @Column(name = "analytics", columnDefinition = "TEXT")
    private String analytics;

}
