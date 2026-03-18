package co.ke.emtechhousee.emtr.Settlements.configurations.ratemaintenance;

import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Models.Subsidiary;
import co.ke.emtechhousee.emtr.Settlements.configurations.ratemaintenance.enums.RangeType;
import co.ke.emtechhousee.emtr.Settlements.configurations.ratemaintenance.ranges.RmRanges;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@NoArgsConstructor
@AllArgsConstructor
@Getter
@Setter
@Table(name = "rate_maintenance")
public class RateMaintenance {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "subsidiary_id", nullable = false)
    private Subsidiary subsidiary;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "module_type_id", nullable = false)
    private ModuleType moduleType;

    @Column(name = "rate_code", nullable = false, length = 50)
    private String rateCode;

    @Enumerated(EnumType.STRING)
    @Column(name = "range_type", nullable = false, length = 30)
    private RangeType rangeType;

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @OneToMany(mappedBy = "rateMaintenance", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<RmRanges> rmRanges = new ArrayList<>();

    @Column(name = "created_by", nullable = false, length = 255)
    private String createdBy;

    @Column(name = "created_date", nullable = false, updatable = false)
    private LocalDateTime createdDate;

    @Column(name = "updated_by", length = 255)
    private String updatedBy;

    @Column(name = "updated_date")
    private LocalDateTime updatedDate;

    @Column(name = "verified_by", length = 255)
    private String verifiedBy;

    @Column(name = "verified_date")
    private LocalDateTime verifiedDate;

    public void addRange(RmRanges range) {
        rmRanges.add(range);
        range.setRateMaintenance(this);
    }

    public void removeRange(RmRanges range) {
        rmRanges.remove(range);
        range.setRateMaintenance(null);
    }
}
