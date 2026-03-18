package co.ke.emtechhousee.emtr.Settlements.configurations.ratemaintenance;

import co.ke.emtechhousee.emtr.Settlements.configurations.ratemaintenance.enums.RangeType;
import co.ke.emtechhousee.emtr.Settlements.configurations.ratemaintenance.ranges.RmRanges;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

@Entity
@NoArgsConstructor
@AllArgsConstructor
public class RateMaintenance {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long subsidiaryId;
    private Long moduleTypeId;
    private String rateCode;
    private RangeType rangeType;
    private String status; // Pending / Approved

    @OneToOne(fetch = FetchType.EAGER)
    private List<RmRanges> rmRanges;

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

}
