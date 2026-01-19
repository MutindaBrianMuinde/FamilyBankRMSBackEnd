package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "gfr_recontypes_config")
@Data
@NoArgsConstructor
public class GFRReconTypeConfig {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long glMaintenanceId;

    @Column(nullable = false)
    private Long fileConfigId;

    @Column(nullable = false)
    private String configName;

    @Column(nullable = false)
    private String mgtType;

    @OneToMany(targetEntity = GFRFiletypeConfig.class, cascade = CascadeType.ALL, fetch = FetchType.LAZY, orphanRemoval = true)
    @JoinColumn(name = "recontype_id", referencedColumnName = "id")
    private List<GFRFiletypeConfig> fileTypes = new ArrayList<>();
}