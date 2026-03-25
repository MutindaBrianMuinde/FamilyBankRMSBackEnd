package co.ke.emtechhousee.emtr.Settlements.dto;

import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleSession;
import lombok.Data;

@Data
public class SettlementProcessRequest {

    private Long moduleTypeId;

    private String settlementDate;

    private ModuleSession moduleSession;
}