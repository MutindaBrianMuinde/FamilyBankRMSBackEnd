package co.ke.emtechhousee.emtr.ChargeIdentifier.Models;

import co.ke.emtechhousee.emtr.ChargeIdentifier.Enum.ChargeIdentificationType;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.models.MatchingConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.Date;

@Entity
@Table(name = "charge_identifier")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ChargeIdentifier {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "module_type_id")
    private ModuleType moduleType;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "gl_maintenance_id")
    private GlMaintenance glMaintenance;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ChargeIdentificationType identificationType;
    @Enumerated(EnumType.STRING)
    private SourceType sourceType;
    @Column(columnDefinition = "LONGTEXT", nullable = false)
    private String conditions;
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "matching_config_id", nullable = false)
    private MatchingConfig matchingConfig;
    private String createdBy;
    private LocalDateTime createdAt;
    private String updatedBy;
    private LocalDateTime updatedAt;
}