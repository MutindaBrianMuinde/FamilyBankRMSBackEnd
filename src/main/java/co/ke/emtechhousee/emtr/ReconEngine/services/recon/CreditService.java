package co.ke.emtechhousee.emtr.ReconEngine.services.recon;

import co.ke.emtechhousee.emtr.ReconEngine.models.CreditAmortizationMovement;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.CreditAmortizationMovementRepository;
import co.ke.emtechhousee.emtr.Utils.Consants.CONSTANTS;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;


@Service
@RequiredArgsConstructor
@Slf4j
public class CreditService {

    private final CreditAmortizationMovementRepository creditAmortizationMovementRepository;

    // Buffered per-thread so ledger entries accumulate across the whole matching loop and are
    // written with a single saveAll() instead of one flush/commit per matched pair — see flushLedgerEntries().
    private static final ThreadLocal<List<CreditAmortizationMovement>> pendingLedgerEntries = ThreadLocal.withInitial(ArrayList::new);

    public void processCreditAmortizationGroup(Map<String, Transactions> coreGroup,
                                                Map<String, Transactions> thirdPartyGroup,
                                                ReconciliationEngine.MatchResult matchResult,
                                                String groupKey,
                                                Date processingDate,
                                                Long sessionId) {


        boolean amortizeCredits = Stream.concat(coreGroup.values().stream(), thirdPartyGroup.values().stream())
                .map(Transactions::getModuleType)
                .filter(java.util.Objects::nonNull)
                .findFirst()
                .map(mt -> Boolean.TRUE.equals(mt.getAmortizeCredits()))
                .orElse(false);


        List<Transactions> debits = new ArrayList<>();
        List<Transactions> credits = new ArrayList<>();
        Stream.concat(coreGroup.values().stream(), thirdPartyGroup.values().stream()).forEach(txn -> {
            if (txn.getTranType() == null) {
                return;
            }
            String type = txn.getTranType().toUpperCase();
            boolean isDebitType = type.equals(CONSTANTS.Debit);
            boolean isCreditType = type.equals(CONSTANTS.Credit);
            if (amortizeCredits) {
                if (isCreditType) {
                    debits.add(txn);
                } else if (isDebitType) {
                    credits.add(txn);
                }
            } else {
                if (isDebitType) {
                    debits.add(txn);
                } else if (isCreditType) {
                    credits.add(txn);
                }
            }
        });

        // FIFO queue: oldest debit first, so credits amortize one debit fully before spilling over to the next
        debits.sort(Comparator
                .comparing(Transactions::getReconDate, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(Transactions::getId, Comparator.nullsLast(Comparator.naturalOrder())));
        credits.sort(Comparator
                .comparing(Transactions::getReconDate, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(Transactions::getId, Comparator.nullsLast(Comparator.naturalOrder())));

        // Transactions.equals/hashCode is field-value-based, but we want to track the remaining balance of each debit by object identity, so use an IdentityHashMap
        Map<Transactions, BigDecimal> remainingByDebit = new IdentityHashMap<>();
        for (Transactions debit : debits) {
            remainingByDebit.put(debit, debit.getTranAmount() != null ? debit.getTranAmount() : BigDecimal.ZERO);
        }

        Set<Transactions> touchedDebits = Collections.newSetFromMap(new IdentityHashMap<>());
        Set<Transactions> unappliedCredits = Collections.newSetFromMap(new IdentityHashMap<>());
        List<CreditAmortizationMovement> ledgerEntries = new ArrayList<>();
        int debitPointer = 0;

        for (Transactions credit : credits) {
            BigDecimal remainingToApply = credit.getTranAmount() != null ? credit.getTranAmount() : BigDecimal.ZERO;
            boolean creditApplied = false;

            while (remainingToApply.compareTo(BigDecimal.ZERO) > 0 && debitPointer < debits.size()) {
                Transactions currentDebit = debits.get(debitPointer);
                BigDecimal currentRemaining = remainingByDebit.get(currentDebit);

                if (currentRemaining.compareTo(BigDecimal.ZERO) <= 0) {
                    debitPointer++;
                    continue;
                }

                boolean isLastDebit = debitPointer == debits.size() - 1;
                BigDecimal applied = isLastDebit ? remainingToApply : remainingToApply.min(currentRemaining);
                BigDecimal debitRemainingAfter = currentRemaining.subtract(applied);
                remainingByDebit.put(currentDebit, debitRemainingAfter);
                remainingToApply = remainingToApply.subtract(applied);
                touchedDebits.add(currentDebit);
                creditApplied = true;

                boolean canLinkMovement = credit.getUniqueRef() != null && !credit.getUniqueRef().isBlank()
                        && currentDebit.getUniqueRef() != null && !currentDebit.getUniqueRef().isBlank();
                if (canLinkMovement) {
                    ledgerEntries.add(CreditAmortizationMovement.builder()
                            .creditRef(credit.getUniqueRef())
                            .debitRef(currentDebit.getUniqueRef())
                            .appliedAmount(applied)
                            .previousAmount(currentRemaining)
                            .pendingAmount(debitRemainingAfter)
                            .movementDate(processingDate)
                            .sessionId(sessionId)
                            .glMaintenance(currentDebit.getGlMaintenance())
                            .build());
                } else {
                    log.warn("Credit amortization: credit RRN={} or debit RRN={} has no uniqueRef — movement-ledger link skipped for this application", credit.getRrn(), currentDebit.getRrn());
                }
                if (credit.getCorrespondingRef() == null || credit.getCorrespondingRef().isBlank()) {
                    credit.setCorrespondingRef(currentDebit.getUniqueRef());
                }

                if (debitRemainingAfter.compareTo(BigDecimal.ZERO) <= 0) {
                    debitPointer++;
                }
            }

            if (creditApplied) {
                markAsMovement(credit, processingDate, sessionId, "Amortized against debit(s) via credit-amortization FIFO queue");
            } else {
                unappliedCredits.add(credit);
                credit.setStatus(CONSTANTS.PENDING);
                credit.setDescription("Credit amortization: no remaining debit balance available in group " + groupKey + " to apply this credit against");
            }
        }

        if (!ledgerEntries.isEmpty()) {
            pendingLedgerEntries.get().addAll(ledgerEntries);
        }

        Set<Transactions> unresolvedDebits = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Transactions debit : debits) {
            BigDecimal debitRemaining = remainingByDebit.get(debit);
            if (debitRemaining.compareTo(BigDecimal.ZERO) == 0) {
                debit.setTranAmount(BigDecimal.ZERO);
                debit.setTotalAmount(BigDecimal.ZERO);
                markAsResolved(debit, processingDate, sessionId);
            } else if (debitRemaining.compareTo(BigDecimal.ZERO) < 0) {
                unresolvedDebits.add(debit);
                debit.setTranAmount(debitRemaining);
                debit.setTotalAmount(debitRemaining);
                debit.setStatus(CONSTANTS.PENDING);
                debit.setMovementRecorded(true);
                debit.setDescription("Overpaid by credits in FIFO queue; original amount " + debit.getOriginalAmount() + ", now carrying a negative (overpaid) balance of " + debitRemaining);
            } else {
                unresolvedDebits.add(debit);
                if (touchedDebits.contains(debit)) {
                    debit.setTranAmount(debitRemaining);
                    debit.setTotalAmount(debitRemaining);
                    debit.setStatus(CONSTANTS.PENDING);
                    debit.setMovementRecorded(true);
                    debit.setDescription("Amortized by credits in FIFO queue; original amount " + debit.getOriginalAmount() + ", remainder " + debitRemaining + " carried forward as outstanding");
                }
            }
        }

        Set<Transactions> excluded = Collections.newSetFromMap(new IdentityHashMap<>());
        excluded.addAll(unresolvedDebits);
        excluded.addAll(unappliedCredits);
        registerGroupMembership(coreGroup, thirdPartyGroup, matchResult, groupKey, excluded);
    }


    private void registerGroupMembership(Map<String, Transactions> coreGroup, Map<String, Transactions> thirdPartyGroup, ReconciliationEngine.MatchResult matchResult, String groupKey, Set<Transactions> excluded) {
        int index = 0;
        for (Map.Entry<String, Transactions> entry : coreGroup.entrySet()) {
            if (excluded.contains(entry.getValue())) continue;
            matchResult.coreToThirdParty.put(entry.getKey(), "__syn_" + groupKey + "_tp_" + (index++));
            matchResult.matchedByRule.put(entry.getKey(), "CREDIT_AMORTIZATION");
        }
        for (Map.Entry<String, Transactions> entry : thirdPartyGroup.entrySet()) {
            if (excluded.contains(entry.getValue())) continue;
            matchResult.coreToThirdParty.put("__syn_" + groupKey + "_core_" + (index++), entry.getKey());
        }
    }


    private void markAsMovement(Transactions txn, Date processingDate, Long sessionId, String description) {
        txn.setStatus(CONSTANTS.MOVEMENT);
        txn.setMatchDate(processingDate);
        txn.setMatchedOnSessionId(sessionId);
        txn.setLastCheckedDate(processingDate);
        if (sessionId != null) {
            txn.setLastCheckedSessionId(sessionId);
        }
        txn.setDescription(description);
    }

    private void markAsResolved(Transactions txn, Date processingDate, Long sessionId) {
        txn.setStatus(CONSTANTS.RESOLVED);
        txn.setMatchDate(processingDate);
        txn.setMatchedOnSessionId(sessionId);
        txn.setLastCheckedDate(processingDate);
        if (sessionId != null) {
            txn.setLastCheckedSessionId(sessionId);
        }
        txn.setDescription("Fully amortized by credits on " + processingDate);
    }

    /**
     * Persists all ledger entries buffered by processCreditAmortizationGroup() calls on this thread
     * in one saveAll(). Must be called once after the matching loop for a reconciliation run completes —
     * calling saveAll() per match instead forces a full Hibernate dirty-check flush of the entire
     * persistence context on every match, which is quadratic in the number of matches.
     */
    public void flushLedgerEntries() {
        List<CreditAmortizationMovement> entries = pendingLedgerEntries.get();
        if (!entries.isEmpty()) {
            creditAmortizationMovementRepository.saveAll(entries);
            entries.clear();
        }
    }

    public void cleanUp() {
        pendingLedgerEntries.remove();
    }
}
