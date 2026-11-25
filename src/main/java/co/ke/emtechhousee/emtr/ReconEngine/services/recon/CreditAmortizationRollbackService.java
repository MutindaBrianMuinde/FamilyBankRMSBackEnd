package co.ke.emtechhousee.emtr.ReconEngine.services.recon;

import co.ke.emtechhousee.emtr.ReconEngine.models.CreditAmortizationMovement;
import co.ke.emtechhousee.emtr.ReconEngine.models.CreditAmortizationTracker;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.CreditAmortizationMovementRepository;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.CreditAmortizationTrackerRepository;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.TransactionsRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.Utils.Consants.CONSTANTS;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Models.ReconMgt;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Service.ReconMgtService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Counterpart to {@link CreditService#processCreditAmortizationGroup}: undoes the ledger
 * entries and transaction mutations that method produced, for rollback. Only relevant to
 * modules with {@code ModuleType.creditAmortizationEnabled = true} — callers are expected to
 * check that flag before invoking this, since it's the only thing that gates whether the
 * ledger this service reads from is ever populated in the first place.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class CreditAmortizationRollbackService {

    private final CreditAmortizationMovementRepository creditAmortizationMovementRepository;
    private final CreditAmortizationTrackerRepository creditAmortizationTrackerRepository;
    private final TransactionsRepository transactionsRepository;
    private final ReconMgtService reconMgtService;

    // Undoes what CreditService.processCreditAmortizationGroup() did on targetDate: each
    // movement dated targetDate mutated a debit's tranAmount/totalAmount down and marked the
    // applying credit as MOVEMENT. Range rollbacks process dates latest-first, so by the time
    // an earlier date's debit is itself rolled back, every later date's movement against it
    // has already been reversed here — this only needs to undo the day currently being rolled
    // back, not chase movements recorded on other dates.
    public void reverseMovements(GlMaintenance glInfo, Date targetDate, Long sessionId, StringBuilder logBuilder) {
        List<CreditAmortizationMovement> movements = sessionId != null
                ? creditAmortizationMovementRepository
                        .findByGlMaintenanceAndMovementDateGreaterThanEqualAndSessionIdOrderByMovementDateDesc(
                                glInfo, targetDate, sessionId)
                : creditAmortizationMovementRepository
                        .findByGlMaintenanceAndMovementDateGreaterThanEqualOrderByMovementDateDesc(glInfo, targetDate);

        // CreditAmortizationTracker snapshots every outstanding record touched that day, not
        // just ones tied to a ledger movement — so this has to run even when `movements` is
        // empty, otherwise a no-movement day's tracker rows (a debit simply carried forward
        // unchanged) would survive the rollback and keep answering "balance as of" queries for
        // a day that, as far as the rest of the system is concerned, never happened.
        //
        // Mirrors GlobalRollBackServiceImpl's handleNoSessionTransaction/findTrackerForDate/
        // removeTrackerEntry for NewOutstandingTracker: restore each affected transaction's
        // status to whatever its tracker says it was as of the previous (surviving) recon
        // date, then remove the tracker rows created on the date being rolled back.
        List<CreditAmortizationTracker> trackerEntries =
                creditAmortizationTrackerRepository
                        .findByTransaction_GlMaintenanceAndReconDateGreaterThanEqual(glInfo, targetDate);
        if (!trackerEntries.isEmpty()) {
            Long moduleTypeId = glInfo.getModuleType() != null ? glInfo.getModuleType().getId() : null;
            Date previousDate = resolvePreviousReconDate(moduleTypeId, sessionId);

            if (previousDate != null) {
                Set<Transactions> affectedTransactions = new HashSet<>();
                for (CreditAmortizationTracker entry : trackerEntries) {
                    if (entry.getTransaction() != null) {
                        affectedTransactions.add(entry.getTransaction());
                    }
                }
                for (Transactions transaction : affectedTransactions) {
                    creditAmortizationTrackerRepository
                            .findByTransactionIdAndLastSeenDate(transaction.getId(), previousDate)
                            .map(CreditAmortizationTracker::getStatus)
                            .ifPresent(previousStatus -> {
                                transaction.setStatus(previousStatus);
                                transactionsRepository.save(transaction);
                            });
                }
            }

            creditAmortizationTrackerRepository.deleteAll(trackerEntries);
            String trackerLogMsg = String.format("SUCCESS: Removed %d credit-amortization tracker snapshot(s) for GL Number: %s and Date: %s.%n",
                    trackerEntries.size(), glInfo.getGlNumber(), targetDate);
            log.info(trackerLogMsg);
            logBuilder.append(trackerLogMsg);
        }

        if (movements.isEmpty()) {
            return;
        }

        for (CreditAmortizationMovement movement : movements) {
            BigDecimal appliedAmount = movement.getAppliedAmount() != null ? movement.getAppliedAmount() : BigDecimal.ZERO;

            transactionsRepository.findByUniqueRefAndGlMaintenance(movement.getDebitRef(), glInfo).ifPresent(debit -> {
                BigDecimal restoredAmount = (debit.getTranAmount() != null ? debit.getTranAmount() : BigDecimal.ZERO).add(appliedAmount);
                debit.setTranAmount(restoredAmount);
                debit.setTotalAmount(restoredAmount);
                debit.setStatus(CONSTANTS.PENDING);
                debit.setDescription("Rollback reversed a credit-amortization movement dated " + targetDate
                        + "; balance restored to " + restoredAmount);
                transactionsRepository.save(debit);
            });

            transactionsRepository.findByUniqueRefAndGlMaintenance(movement.getCreditRef(), glInfo).ifPresent(credit -> {
                credit.setStatus(CONSTANTS.PENDING);
                credit.setMatchDate(null);
                credit.setMatchedOnSessionId(null);
                if (movement.getDebitRef() != null && movement.getDebitRef().equals(credit.getCorrespondingRef())) {
                    credit.setCorrespondingRef(null);
                }
                credit.setDescription("Rollback of credit-amortization movement dated " + targetDate + "; unmatched, available for re-matching");
                transactionsRepository.save(credit);
            });
        }

        creditAmortizationMovementRepository.deleteAll(movements);

        String logMsg = String.format("SUCCESS: Reversed %d credit-amortization movement(s) for GL Number: %s and Date: %s.%n",
                movements.size(), glInfo.getGlNumber(), targetDate);
        log.info(logMsg);
        logBuilder.append(logMsg);
    }

    // Same source of truth GlobalRollBackServiceImpl uses for "previousDate" — the second most
    // recent COMPLETED recon date for the module, not simply targetDate minus a calendar day
    // (recon doesn't necessarily run every day, e.g. across weekends).
    private Date resolvePreviousReconDate(Long moduleTypeId, Long sessionId) {
        if (moduleTypeId == null) {
            return null;
        }
        ReconMgt rmgt = reconMgtService.fetchSecondLatestSuccessRmgtByModule(moduleTypeId, sessionId);
        return rmgt != null ? rmgt.getReconDate() : null;
    }
}
