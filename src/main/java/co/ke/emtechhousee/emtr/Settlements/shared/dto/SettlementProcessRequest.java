package co.ke.emtechhousee.emtr.Settlements.shared.dto;

import lombok.Data;

@Data
public class SettlementProcessRequest {

    private Long moduleTypeId;

    private String settlementDate;
}