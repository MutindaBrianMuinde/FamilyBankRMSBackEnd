package co.ke.emtechhousee.emtr.Settlements.dto;

import lombok.Data;

@Data
public class SettlementProcessRequest {

    private Long moduleTypeId;

    private String settlementDate;
}