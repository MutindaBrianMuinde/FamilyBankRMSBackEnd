package co.ke.emtechhousee.emtr.settlements.configurations.GlConfigs.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class SettlementGlConfigResponse {

    private Long id;

    private String glAccount;

    private String configType;

    private String moduleTypeName;

    private String currencyName;

    private String subsidiaryName;

    private String approvalStatus;

    private Boolean status;
}