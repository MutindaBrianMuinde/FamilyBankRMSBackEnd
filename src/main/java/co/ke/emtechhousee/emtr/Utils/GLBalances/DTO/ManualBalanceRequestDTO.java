package co.ke.emtechhousee.emtr.Utils.GLBalances.DTO;

import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class ManualBalanceRequestDTO {
    @NotNull(message = "glMaintenanceId is required")
    private Long glMaintenanceId;

    @NotBlank(message = "reconDate is required")
    private String reconDate;

    @NotNull(message = "sourceType is required")
    private SourceType sourceType;

    private Double openingBalance;
    private Double closingBalance;
    private Long sessionId;
    private String customSource;
    private String fileTag;
    private Long branchId;
    private Long currencyId;
}
