package co.ke.emtechhousee.emtr.Summary.Models;

import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import jakarta.persistence.*;
import lombok.*;

@AllArgsConstructor
@NoArgsConstructor
@Data
@Entity
@Table(name = "summary_config")
@Builder
public class SummaryConfig {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne
    @JoinColumn(name = "module_type_id")
    private ModuleType moduleType;

    @Column(name = "config_values", columnDefinition = "LONGTEXT", nullable = false)
    private String configValues;
}
