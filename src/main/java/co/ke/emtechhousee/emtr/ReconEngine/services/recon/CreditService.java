package co.ke.emtechhousee.emtr.ReconEngine.services.recon;

import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.Utils.Consants.CONSTANTS;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;


@Service
@RequiredArgsConstructor
@Slf4j
public class CreditService {

    public void processCreditAmortizationGroup(Map<String, Transactions> coreGroup,
                                                Map<String, Transactions> thirdPartyGroup,
                                                ReconciliationEngine.MatchResult matchResult,
                                                String groupKey,
                                                Date processingDate,
                                                Long sessionId) {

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

        if (debits.size() != 1) {
            log.warn("Credit amortization: group {} has {} debit record(s), expected exactly 1 — skipping automatic amortization; flagging for manual review", groupKey, debits.size());
            Stream.concat(coreGroup.values().stream(), thirdPartyGroup.values().stream())
                    .forEach(txn -> {
                        txn.setStatus(CONSTANTS.PARTIAL_MATCH);
                        txn.setDescription("Credit amortization requires exactly one debit per group; found " + debits.size());
                    });
            return;
        }

        Transactions debit = debits.get(0);

        BigDecimal creditsSum = credits.stream()
                .map(Transactions::getTranAmount)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal debitAmount = debit.getTranAmount() != null ? debit.getTranAmount() : BigDecimal.ZERO;
        BigDecimal remainder = debitAmount.subtract(creditsSum);
        boolean debitResolved = remainder.compareTo(BigDecimal.ZERO) <= 0;


        registerGroupMembership(coreGroup, thirdPartyGroup, matchResult, groupKey, debitResolved ? null : debit);

        boolean canLinkMovements = debit.getUniqueRef() != null && !debit.getUniqueRef().isBlank();

        for (Transactions credit : credits) {
            markAsMovement(credit, processingDate, sessionId, "Amortized against debit Ref: " + debit.getRefNum());
            if (canLinkMovements) {
                credit.setCorrespondingRef(debit.getUniqueRef());
            } else {
                log.warn("Credit amortization: debit RRN={} has no uniqueRef — movement-history link left unset for its credits", debit.getRrn());
            }
        }

        if (debit.getOriginalAmount() == null) {
            debit.setOriginalAmount(debitAmount);
        }

        if (debitResolved) {
            debit.setTranAmount(BigDecimal.ZERO);
            debit.setTotalAmount(BigDecimal.ZERO);
            markAsResolved(debit, processingDate, sessionId);
        } else {
            debit.setTranAmount(remainder);
            debit.setTotalAmount(remainder);
            debit.setStatus(CONSTANTS.PENDING);
            debit.setDescription("Amortized by credits totalling " + creditsSum + "; original amount " + debit.getOriginalAmount() + ", remainder " + remainder + " carried forward as outstanding");
        }
    }


    private void registerGroupMembership(Map<String, Transactions> coreGroup, Map<String, Transactions> thirdPartyGroup, ReconciliationEngine.MatchResult matchResult, String groupKey, Transactions excluded) {
        int index = 0;
        for (Map.Entry<String, Transactions> entry : coreGroup.entrySet()) {
            if (entry.getValue() == excluded) continue;
            matchResult.coreToThirdParty.put(entry.getKey(), "__syn_" + groupKey + "_tp_" + (index++));
            matchResult.matchedByRule.put(entry.getKey(), "CREDIT_AMORTIZATION");
        }
        for (Map.Entry<String, Transactions> entry : thirdPartyGroup.entrySet()) {
            if (entry.getValue() == excluded) continue;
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
}
