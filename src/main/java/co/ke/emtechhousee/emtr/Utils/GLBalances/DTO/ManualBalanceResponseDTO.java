package co.ke.emtechhousee.emtr.Utils.GLBalances.DTO;

import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ManualBalanceResponseDTO {
    private Long id;
    private String glAccount;
    private Long glMaintenanceId;
    private String glName;
    private Long moduleTypeId;
    private String moduleName;
    private Double openingBalance;
    private Double closingBalance;
    private SourceType sourceType;
    private String reconDate;
    private Long sessionId;
    private String sessionName;
    private String customSource;
    private Boolean manuallyInserted;
}
