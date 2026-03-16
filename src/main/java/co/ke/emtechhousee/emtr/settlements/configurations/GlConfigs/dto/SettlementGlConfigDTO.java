package co.ke.emtechhousee.emtr.settlements.configurations.GlConfigs.dto;

import co.ke.emtechhousee.emtr.settlements.configurations.GlConfigs.models.SettlementGlConfig.ApprovalStatus;
import co.ke.emtechhousee.emtr.settlements.configurations.GlConfigs.models.SettlementGlConfig.ConfigType;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class SettlementGlConfigDTO {

    private Long id;

    @NotBlank(message = "GL Account is required")
    private String glAccount;

    @NotNull(message = "Config Type is required")
    private ConfigType configType;

    @NotNull(message = "Module Type ID is required")
    private Long moduleTypeId;

    private String moduleTypeName;

    @NotNull(message = "Currency ID is required")
    private Long currencyId;

    private String currencyName;

    private Long subsidiaryId;

    private String subsidiaryName;

    private Boolean status;

    private String reason;

    private ApprovalStatus approvalStatus;

    private String createdBy;

    private String verifiedBy;
}