package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model;

import lombok.Data;
import lombok.NoArgsConstructor;

import jakarta.persistence.*;
import java.util.*;

@Entity
@Table(name = "gfr_products_config")
@Data
@NoArgsConstructor
public class GFRProductConfig {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long glMaintenanceId;

    @Column(nullable = false)
    private Long fileConfigId;

    @Column(columnDefinition = "BIGINT DEFAULT NULL")
    private Long sessionId;

    @Column(columnDefinition = "BIGINT DEFAULT NULL")
    private Long moduleTypeId;

    @Column(nullable = false)
    private String configName;

    @Column(nullable = false)
    private Date createdAt;

    @Column(nullable = false)
    private String createdBy;

    private Date updatedAt;
    private String updatedBy;

    @OneToMany(targetEntity = GFRReconTypeConfig.class, cascade = CascadeType.ALL, fetch = FetchType.LAZY, orphanRemoval = true)
    @JoinColumn(name = "products_config_id", referencedColumnName = "id")
    private List<GFRReconTypeConfig> reconTypes = new ArrayList<>();
}
