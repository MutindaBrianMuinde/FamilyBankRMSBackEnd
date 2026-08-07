package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model;

import com.fasterxml.jackson.annotation.JsonBackReference;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "gfr_amount_adjustments")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AmountAdjustment {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "column_index", nullable = false)
    private Integer columnIndex;

    @Column(name = "operation", nullable = false, length = 20)
    private String operation; // ADD or SUBTRACT

    @Column(name = "label", length = 200)
    private String label; // Optional user description (e.g., "Commission")

    @Builder.Default
    @Column(name = "enabled", columnDefinition = "boolean default true")
    private Boolean enabled = true;

    @Builder.Default
    @Column(name = "priority")
    private Integer priority = 0;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "filetype_config_id")
    @JsonBackReference("filetypeConfig-amountAdjustments")
    private GFRFiletypeConfig filetypeConfig;
}
