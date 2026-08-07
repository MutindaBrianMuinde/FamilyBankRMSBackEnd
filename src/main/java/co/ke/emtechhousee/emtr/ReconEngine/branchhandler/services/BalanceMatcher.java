package co.ke.emtechhousee.emtr.ReconEngine.branchhandler.services;

import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.ReconEngine.services.recon.ReconciliationEngine;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.enums.ReconType;
import co.ke.emtechhousee.emtr.Utils.Consants.CONSTANTS;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceValidationException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Slf4j
public class BalanceMatcher {

    public ReconciliationEngine.MatchResult confirmBalances(Date processingDate, ModuleType moduleType, Map<String, Map<String, Transactions>>coreRrnGroups, Map<String, Map<String, Transactions>>thirdPartyRrnGroups) {

        if (!ReconType.BRANCH.equals(moduleType.getReconType())) {
            throw new ResourceValidationException("Auto balancing feature currently only available for Branch GLs. Under development for other GLs.");
        }

        ReconciliationEngine.MatchResult matchResult = new ReconciliationEngine.MatchResult();

        for (Map.Entry<String, Map<String, Transactions>> coreEntry : coreRrnGroups.entrySet()) {
            String groupKey = coreEntry.getKey();
            Map<String, Transactions> coreDupKeyMap = coreEntry.getValue();

            Map<String, Transactions> tpDupKeyMap = thirdPartyRrnGroups.get(groupKey);
            if (tpDupKeyMap == null || tpDupKeyMap.isEmpty()) {
                markGroupAsPending(new java.util.ArrayList<>(coreDupKeyMap.values()), "MISMATCH");
                continue;
            }

            Transactions first = coreDupKeyMap.values().iterator().next();
            BigDecimal coreClosingBalance = first.getClosingBalance() != null ? first.getClosingBalance().abs()  : null;

            if (coreClosingBalance == null) {
                markGroupAsPending(new ArrayList<>(coreDupKeyMap.values()), "First txn is missing CLS_BAL");
                continue;
            }

            Map.Entry<String, Transactions> tpEntry = tpDupKeyMap.entrySet().iterator().next();
            String tpDupKey = tpEntry.getKey();
            Transactions tpTxn = tpEntry.getValue();
            BigDecimal tpClosingBalance = tpTxn.getClosingBalance();
            if (tpClosingBalance == null) {
                markGroupAsPending(new ArrayList<>(coreDupKeyMap.values()), "Missing thirdparty CLS_BAL");
                markAsPending(tpTxn, "Missing thirdparty CLS_BAL");
                continue;
            }

            GlMaintenance gl = first.getGlMaintenance();
            BigDecimal tol = resolveTolerance(gl);
            BigDecimal diff = coreClosingBalance.subtract(tpClosingBalance).abs();

            if (diff.compareTo(tol) > 0) {
                markGroupAsPending(new ArrayList<>(coreDupKeyMap.values()), "BALANCE_MISMATCH");
                markAsPending(tpTxn, "BALANCE_MISMATCH");
                continue;
            }

            for (Map.Entry<String, Transactions> coreEntry2 : coreDupKeyMap.entrySet()) {
                String coreDupKey = coreEntry2.getKey();
                Transactions coreTxn = coreEntry2.getValue();
                markAsMatched(coreTxn, tpTxn.getUniqueRef(), processingDate);
                matchResult.coreToThirdParty.put(coreDupKey, tpDupKey);
                matchResult.matchedByRule.put(coreDupKey, "AUTO_BALANCE_CLOSING_BALANCE_MATCH");
            }

            markAsMatched(tpTxn, first.getUniqueRef(), processingDate);

        }

        return matchResult;
    }

    private BigDecimal resolveTolerance(GlMaintenance gl) {
        if (gl != null && gl.getTolerance() != null && gl.getTolerance().compareTo(BigDecimal.ZERO) > 0) {
            return gl.getTolerance();
        }
        return BigDecimal.ZERO;
    }

    private void markAsMatched(Transactions txn, String correspondingRef, Date matchDate) {
        txn.setStatus(CONSTANTS.MATCH);
        txn.setMatchDate(matchDate);
        txn.setCorrespondingRef(correspondingRef);
        txn.setDescription("AUTO_BALANCE_CLOSING_BALANCE_MATCH");
    }

    private void markAsPending(Transactions txn, String reason) {
        txn.setExceptionReason(reason);
    }

    private void markGroupAsPending(List<Transactions> group, String reason) {
        group.forEach(txn -> markAsPending(txn, reason));
    }
}