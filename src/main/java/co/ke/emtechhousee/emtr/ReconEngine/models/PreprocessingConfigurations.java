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
    private SourceType sourceType;

    private String columnName;

    @Enumerated(EnumType.STRING)
    private AmountOperation operation;

    @Column(precision = 30, scale = 10)
    private BigDecimal operationValue;

    @Builder.Default
    private Boolean active = true;

    private String description;
    @Builder.Default
    private Boolean engageValueStreaming = false;
    @Builder.Default
    private Boolean engageMultiPairerResolution = false;
    @Builder.Default
    private Boolean isControlledGl = false;
    @Builder.Default
    private Boolean engagePredictiveMatching = false;

}
