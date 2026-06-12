package co.ke.emtechhousee.emtr.ReconEngine.fampay;

import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.Utils.Consants.CONSTANTS;
import lombok.extern.slf4j.Slf4j;

import java.util.List;
import java.util.Map;

@Slf4j
public class Classifier {

    public void classify(Map<String, List<Transactions>> groupedByBranchCode) {

        for (Map.Entry<String, List<Transactions>> entry : groupedByBranchCode.entrySet()) {
            String branchCode = entry.getKey();
            List<Transactions> branchTransactions = entry.getValue();

            List<Transactions> credits = branchTransactions.stream().filter(tx -> CONSTANTS.Credit.equalsIgnoreCase(tx.getTranType())).toList();

            List<Transactions> debits = branchTransactions.stream().filter(tx -> CONSTANTS.Debit.equalsIgnoreCase(tx.getTranType())).toList();

            classifyBranch(branchCode, credits, debits);
        }
    }

    private void classifyBranch(String branchCode, List<Transactions> credits, List<Transactions> debits) {
        // Implementation
    }
}