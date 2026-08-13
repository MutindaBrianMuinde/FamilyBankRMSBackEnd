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
import java.util.UUID;
import java.util.stream.Stream;


@Service
@RequiredArgsConstructor
@Slf4j
public class CreditService {

    private final CreditAmortizationMovementRepository creditAmortizationMovementRepository;

    public void processCreditAmortizationGroup(Map<String, Transactions> coreGroup,
                                                Map<String, Transactions> thirdPartyGroup,
                                                ReconciliationEngine.MatchResult matchResult,
                                                String groupKey,
                                                Date processingDate,
                                                Long sessionId,
                                                List<Transactions> newlyCreatedRecords) {

        List<Transactions> debits = new ArrayList<>();
        List<Transactions> credits = new ArrayList<>();
        Stream.concat(coreGroup.values().stream(), thirdPartyGroup.values().stream()).forEach(txn -> {
            if (txn.getTranType() == null) {
                return;
            }
            String type = txn.getTranType().toUpperCase();
            if (type.contains(CONSTANTS.Debit)) {
                debits.add(txn);
            } else if (type.contains(CONSTANTS.Credit)) {
                credits.add(txn);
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

                BigDecimal applied = remainingToApply.min(currentRemaining);
                remainingByDebit.put(currentDebit, currentRemaining.subtract(applied));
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
                            .movementDate(processingDate)
                            .sessionId(sessionId)
                            .glMaintenance(currentDebit.getGlMaintenance())
                            .build());
                } else {
                    log.warn("Credit amortization: credit RRN={} or debit RRN={} has no uniqueRef — movement-ledger link skipped for this application", credit.getRrn(), currentDebit.getRrn());
                }

                // Keep correspondingRef as a simple pointer to the first debit this credit
                // touched, for callers that only look at a single value; the ledger is the
                // source of truth when a credit cascades across more than one debit.
                if (credit.getCorrespondingRef() == null || credit.getCorrespondingRef().isBlank()) {
                    credit.setCorrespondingRef(currentDebit.getUniqueRef());
                }

                if (remainingByDebit.get(currentDebit).compareTo(BigDecimal.ZERO) <= 0) {
                    debitPointer++;
                }
            }

            if (creditApplied) {
                String description = "Amortized against debit(s) via credit-amortization FIFO queue";
                if (remainingToApply.compareTo(BigDecimal.ZERO) > 0) {
                    description += "; " + remainingToApply + " unapplied (exceeds total outstanding debits in group " + groupKey + ")";
                    newlyCreatedRecords.add(createOverpaymentDebit(credit, debits, remainingToApply, processingDate, groupKey));

                    // The credit itself now represents only the portion that actually applied —
                    // the rest has been spun off into the overpayment debit above, so it must
                    // not also still be reflected here or the same money would be double-counted.
                    BigDecimal originalCreditAmount = credit.getTranAmount() != null ? credit.getTranAmount() : BigDecimal.ZERO;
                    BigDecimal appliedAmount = originalCreditAmount.subtract(remainingToApply);
                    credit.setTranAmount(appliedAmount);
                    credit.setTotalAmount(appliedAmount);
                }
                markAsMovement(credit, processingDate, sessionId, description);
            } else {
                unappliedCredits.add(credit);
                credit.setStatus(CONSTANTS.PARTIAL_MATCH);
                credit.setDescription("Credit amortization: no remaining debit balance available in group " + groupKey + " to apply this credit against");
            }
        }

        if (!ledgerEntries.isEmpty()) {
            creditAmortizationMovementRepository.saveAll(ledgerEntries);
        }

        Set<Transactions> unresolvedDebits = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Transactions debit : debits) {
            BigDecimal debitRemaining = remainingByDebit.get(debit);
            if (debitRemaining.compareTo(BigDecimal.ZERO) <= 0) {
                debit.setTranAmount(BigDecimal.ZERO);
                debit.setTotalAmount(BigDecimal.ZERO);
                markAsResolved(debit, processingDate, sessionId);
            } else {
                unresolvedDebits.add(debit);
                if (touchedDebits.contains(debit)) {
                    debit.setTranAmount(debitRemaining);
                    debit.setTotalAmount(debitRemaining);
                    debit.setStatus(CONSTANTS.PENDING);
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

    // A credit whose amount exceeds every outstanding debit in its group has nowhere left to
    // apply the remainder — previously that leftover was only ever noted in the credit's own
    // description text, invisible to any report or future matching. Record it as a real,
    // negative-amount Debit instead, tagged with the same tranParticular as the group's other
    // debits so it's identifiable as belonging to the same counterparty/series and can be
    // picked up by a future reconciliation for that group. Returned (not saved directly) so
    // the caller can fold it into the same unmatched/classification/persistence pipeline every
    // other transaction in this recon run goes through, instead of it being a side-channel write.
    private Transactions createOverpaymentDebit(Transactions credit, List<Transactions> groupDebits, BigDecimal unappliedAmount, Date processingDate, String groupKey) {
        Transactions representativeDebit = groupDebits.isEmpty() ? null : groupDebits.get(0);
        BigDecimal negatedAmount = unappliedAmount.negate();

        Transactions overpaymentDebit = Transactions.builder()
                .uniqueRef(UUID.randomUUID().toString())
                .tranId("OVERPAY-" + credit.getUniqueRef())
                .tranType(CONSTANTS.Debit)
                .tranAmount(negatedAmount)
                .totalAmount(negatedAmount)
                .originalAmount(negatedAmount)
                .tranParticular(representativeDebit != null ? representativeDebit.getTranParticular() : credit.getTranParticular())
                .glMaintenance(credit.getGlMaintenance())
                .moduleType(credit.getModuleType())
                .source(representativeDebit != null ? representativeDebit.getSource() : credit.getSource())
                .reconDate(processingDate)
                .tranDate(processingDate)
                .status(CONSTANTS.PENDING)
                .description("Overpayment placeholder: credit " + credit.getUniqueRef() + " exceeded outstanding debits in group "
                        + groupKey + " by " + unappliedAmount + " on " + processingDate)
                .outstandingTrackers(new ArrayList<>())
                .build();

        log.info("Created overpayment placeholder debit uniqueRef={} amount={} for group={} (credit={})",
                overpaymentDebit.getUniqueRef(), negatedAmount, groupKey, credit.getUniqueRef());
        return overpaymentDebit;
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
}
