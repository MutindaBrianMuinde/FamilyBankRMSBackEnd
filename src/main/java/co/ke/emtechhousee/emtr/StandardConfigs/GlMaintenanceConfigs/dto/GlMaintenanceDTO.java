package co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.dto;

import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance.ApprovalStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.math.BigDecimal;
import java.util.List;


@Data
@NoArgsConstructor
@AllArgsConstructor
public class GlMaintenanceDTO {

    private Long id;

    @NotBlank(message = "GL Name is required")
    private String glName;

    @NotBlank(message = "GL Number is required")
    private String glNumber;

    private String statementAccountNumber;

    @NotNull(message = "Module Type ID is required")
    private Long moduleTypeId;
    
    private String moduleTypeName;

    private List<Long> currencyIds;

    private List<String> currencyNames;

    private List<Long> branchIds;

    private BigDecimal tolerance;

    private Integer accessFee = 0;

    private Boolean status;

    private Boolean allowFileMiss;

    private Boolean flagVarianceAsCharge;

    private String reason;

    private ApprovalStatus ApprovalStatus;

    private String createdBy;

    private String verifiedBy;

}