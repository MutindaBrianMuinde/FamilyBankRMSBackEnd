package co.ke.emtechhousee.emtr.ReconEngine.utils.pesalinkutils.dtos;

import lombok.Data;

import java.math.BigDecimal;

@Data
public class SeedSerialTrackerRequest {
    private Long moduleTypeId;
    private Long sessionId;
    private String reconDate; // yyyy-MM-dd
    private String boundaryTranId;
    private BigDecimal closingRunningBalance;
}
