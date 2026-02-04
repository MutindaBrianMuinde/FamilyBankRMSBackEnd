package co.ke.emtechhousee.emtr.Summary.Models;

import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import jakarta.persistence.*;
import lombok.*;

@AllArgsConstructor
@NoArgsConstructor
@Data
@Entity
public class SummaryConfig {
    private Long id;
    @OneToOne
    @JoinColumn(name = "module_type_id")
    private ModuleType moduleType;
    @Column(columnDefinition = "LONGTEXT", nullable = false)
    private String values;
}
