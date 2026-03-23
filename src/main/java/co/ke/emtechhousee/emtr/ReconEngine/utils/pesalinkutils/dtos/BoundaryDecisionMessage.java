package co.ke.emtechhousee.emtr.ReconEngine.utils.pesalinkutils.dtos;

import java.math.BigDecimal;

public record BoundaryDecisionMessage(
        Long   moduleTypeId,
        Long   sessionId,
        String reconDate,
        String     boundaryTranId,
        BigDecimal boundaryRunningBalance
) {}