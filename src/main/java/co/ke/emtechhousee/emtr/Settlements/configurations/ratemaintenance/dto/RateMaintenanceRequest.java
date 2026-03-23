package co.ke.emtechhousee.emtr.Settlements.configurations.ratemaintenance.dto;

import co.ke.emtechhousee.emtr.Settlements.configurations.ratemaintenance.enums.RangeType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class RateMaintenanceRequest {

    @NotNull(message = "Subsidiary id is required")
    private Long subsidiaryId;

    @NotNull(message = "Module type id is required")
    private Long moduleTypeId;

    @NotBlank(message = "Rate code is required")
    @Size(max = 50, message = "Rate code must not exceed 50 characters")
    private String rateCode;

    @NotNull(message = "Range type is required")
    private RangeType rangeType;

    @Valid
    @NotEmpty(message = "At least one range is required")
    private List<RmRangesRequest> ranges;
}
