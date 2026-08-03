package co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileConfig;

import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import lombok.*;
import org.hibernate.annotations.DynamicUpdate;

import jakarta.persistence.*;

@ToString
@Data
@AllArgsConstructor
@NoArgsConstructor
@EqualsAndHashCode(of = {"id"})
@DynamicUpdate
@Entity
@Table(uniqueConstraints = {@UniqueConstraint(columnNames = {"fileName", "reconType"})})
@Builder
public class    ReconFileConfig {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "gl_maintenance_id", nullable = false)
    private GlMaintenance glMaintenance;
    private String fileName;
    private String fileType;
    private String fileExtension;
    private String reconType;
    private String fileDateFormat;
    @Column(columnDefinition = "TEXT")
    private String remoteFilePath;
    @Column(columnDefinition = "TEXT")
    private String localFilePath;

    @Column(unique = true)
    private String code;
}
