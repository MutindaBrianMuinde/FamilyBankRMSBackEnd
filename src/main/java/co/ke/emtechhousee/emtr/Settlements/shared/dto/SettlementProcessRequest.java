package co.ke.emtechhousee.emtr.Settlements.shared.dto;

import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleSession;
import lombok.Data;

import java.util.Date;

@Data
public class SettlementProcessRequest {

    private Long moduleTypeId;

    private String settlementDate;

    private Long sessionId;

    private String startDate;
}