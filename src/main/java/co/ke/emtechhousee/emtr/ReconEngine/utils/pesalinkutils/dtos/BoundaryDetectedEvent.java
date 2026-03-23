package co.ke.emtechhousee.emtr.ReconEngine.utils.pesalinkutils.dtos;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record BoundaryDetectedEvent(
        Long   moduleTypeId,
        Long   sessionId,
        String reconDate,
        String        boundaryTranId,
        BigDecimal    boundaryRunningBalance,
        LocalDateTime boundaryColumnR,
        Integer boundarySequenceNumber,
        String detectionMethod
) {}