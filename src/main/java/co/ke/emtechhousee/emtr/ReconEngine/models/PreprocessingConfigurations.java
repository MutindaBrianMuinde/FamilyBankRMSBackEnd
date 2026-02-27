package co.ke.emtechhousee.emtr.ReconEngine.models;


import co.ke.emtechhousee.emtr.ReconEngine.enums.AmountOperation;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

@Entity
@Table(name = "preprocessing_configurations")
@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class PreprocessingConfigurations {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "module_type_id", nullable = false)
    private ModuleType moduleType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private SourceType sourceType;

    @Column(nullable = false)
    private String columnName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private AmountOperation operation;

    @Column(nullable = false, precision = 30, scale = 10)
    private BigDecimal operationValue;

    private Boolean active = true;

    private String description;

    private Boolean engageValueStreaming = false;

    private Boolean engageMultiPairerResolution = false;
}
