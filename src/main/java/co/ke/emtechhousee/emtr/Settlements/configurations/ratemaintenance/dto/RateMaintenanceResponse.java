package co.ke.emtechhousee.emtr.Settlements.configurations.ratemaintenance.dto;

import co.ke.emtechhousee.emtr.Settlements.configurations.ratemaintenance.enums.RangeType;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class RateMaintenanceResponse {

    private Long id;
    private Long subsidiaryId;
    private String subsidiaryName;
    private Long moduleTypeId;
    private String moduleTypeName;
    private String rateCode;
    private RangeType rangeType;
    private String status;
    private List<RmRangesResponse> ranges;
    private String createdBy;
    private LocalDateTime createdDate;
    private String updatedBy;
    private LocalDateTime updatedDate;
    private String verifiedBy;
    private LocalDateTime verifiedDate;
}
