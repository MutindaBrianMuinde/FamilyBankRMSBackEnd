package co.ke.emtechhousee.emtr.ReconEngine.utils.pesalinkutils;

import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.ReconEngine.utils.pesalinkutils.components.BoundaryHandler;
import co.ke.emtechhousee.emtr.ReconEngine.utils.pesalinkutils.components.BoundaryReviewRegistry;
import co.ke.emtechhousee.emtr.ReconEngine.utils.pesalinkutils.dtos.BoundaryDecisionMessage;
import co.ke.emtechhousee.emtr.ReconEngine.utils.pesalinkutils.dtos.BoundaryDetectedEvent;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleSession;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeoutException;

@Slf4j
@Service
@RequiredArgsConstructor
public class SerialService {

    private final BoundaryHandler webSocketHandler;
    private final BoundaryReviewRegistry reviewRegistry;

    public Transactions findBoundary(List<Transactions> workingSlice, Transactions detected, Date reconDate, ModuleSession session, Long moduleTypeId, Set<String> validTranIds) {

        String reconDateStr = reconDate.toInstant()
                .atZone(java.time.ZoneId.of("Africa/Nairobi"))
                .toLocalDate()
                .toString();

        BoundaryDetectedEvent event = new BoundaryDetectedEvent(
                moduleTypeId,
                session.getId(),
                reconDateStr,
                detected.getTranId(),
                detected.getRunningBalance(),
                detected.getColumnR(),
                detected.getSequenceNumber(),
                "LAST_SETTLED"
        );

        boolean pushed = webSocketHandler.pushBoundaryEvent(event);

        if (!pushed) {
            log.warn("Pesalink SerialService: no frontend WebSocket connected for " +
                            "session=[{}]. Proceeding with detected boundary tranId=[{}].",
                    session.getSessionName(), detected.getTranId());
            return detected;
        }

        try {
            BoundaryDecisionMessage decision = reviewRegistry.waitForDecision(
                    moduleTypeId, session.getId(), reconDateStr, validTranIds);

            log.info("Pesalink SerialService: decision received — tranId=[{}] " +
                            "runningBalance=[{}] session=[{}].",
                    decision.boundaryTranId(),
                    decision.boundaryRunningBalance(),
                    session.getSessionName());

            if (decision.boundaryTranId().equals(detected.getTranId())) {
                return detected;
            }

            Transactions override = new Transactions();
            override.setTranId(decision.boundaryTranId());
            override.setRunningBalance(decision.boundaryRunningBalance());
            log.info("Pesalink SerialService: boundary overridden — " +
                            "original=[{}] → override=[{}]",
                    detected.getTranId(), decision.boundaryTranId());
            return override;

        } catch (TimeoutException e) {
            throw new RuntimeException(
                    "Pesalink boundary review timed out for session=[" +
                            session.getSessionName() + "] date=[" + reconDateStr + "]. " +
                            "Reconciliation aborted — please retry.", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException(
                    "Pesalink boundary review interrupted for session=[" +
                            session.getSessionName() + "]. Reconciliation aborted.", e);
        }
    }
}