//package co.ke.emtechhousee.emtr.ReconEngine.branchhandler;
//
//import co.ke.emtechhousee.emtr.StandardConfigs.CurrencyConfigs.Models.Currency;
//import co.ke.emtechhousee.emtr.StandardConfigs.CurrencyConfigs.Repository.CurrencyRepository;
//import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
//import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
//import co.ke.emtechhousee.emtr.Settlements.configurations.branches.Branch;
//import co.ke.emtechhousee.emtr.Settlements.configurations.branches.BranchRepository;
//import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
//import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
//import co.ke.emtechhousee.emtr.Utils.GLBalances.Model.GLBalance;
//import co.ke.emtechhousee.emtr.Utils.GLBalances.Repo.GLBalanceRepository;
//import co.ke.emtechhousee.emtr.exceptions.custom.ResourceValidationException;
//import lombok.RequiredArgsConstructor;
//import lombok.extern.slf4j.Slf4j;
//import org.springframework.stereotype.Service;
//
//import java.math.BigDecimal;
//import java.util.*;
//import java.util.stream.Collectors;
//
//@Service
//@RequiredArgsConstructor
//@Slf4j
//public class BalanceExtractor {
//
//    private final BranchRepository branchRepository;
//    private final CurrencyRepository currencyRepository;
//    private final GLBalanceRepository glBalanceRepository;
//
//    public List<GLBalance> extractBalancesPerBranch(ModuleType moduleType, List<Transactions> branchTransactions, SourceType sourceType) {
//
//        List<Transactions> newTransactions = branchTransactions.stream()
//                .filter(tx -> !tx.isCarriedForward())
//                .toList();
//
//        if (newTransactions.isEmpty()) {
//            return Collections.emptyList();
//        }
//
//        Set<String> branchCodes = newTransactions.stream()
//                .map(Transactions::getBranch)
//                .filter(Objects::nonNull)
//                .collect(Collectors.toSet());
//
//        Map<String, Branch> branchLookup = branchRepository.findByModuleTypeAndBranchCodeIn(moduleType, branchCodes)
//                .stream()
//                .collect(Collectors.toMap(
//                        Branch::getBranchCode,
//                        branch -> branch,
//                        (existing, replacement) -> existing
//                ));
//
//        branchCodes.stream()
//                .filter(code -> !branchLookup.containsKey(code))
//                .findFirst()
//                .ifPresent(code -> {
//                    throw new ResourceValidationException(
//                            String.format("Branch code '%s' is not maintained. " +
//                                    "Please ensure all branch codes are configured before processing.", code)
//                    );
//                });
//
//        // Group by branch and then by currency
//        Map<String, Map<String, List<Transactions>>> grouped = newTransactions.stream()
//                .filter(tx -> tx.getBranch() != null && tx.getTransactionCurrency() != null)
//                .collect(Collectors.groupingBy(
//                        Transactions::getBranch,
//                        Collectors.groupingBy(Transactions::getTransactionCurrency)
//                ));
//
//        List<GLBalance> results = new ArrayList<>();
//        for (Map.Entry<String, Map<String, List<Transactions>>> branchEntry : grouped.entrySet()) {
//            String branchCode = branchEntry.getKey();
//            Branch branch = branchLookup.get(branchCode);
//            Map<String, List<Transactions>> currencyGroup = branchEntry.getValue();
//
//            for (Map.Entry<String, List<Transactions>> currencyEntry : currencyGroup.entrySet()) {
//                String currencyName = currencyEntry.getKey();
//                List<Transactions> txns = currencyEntry.getValue();
//
//                Currency currency = currencyRepository.findByCurrencyName(currencyName)
//                        .orElseThrow(() -> new ResourceValidationException("Currency not found: " + currencyName));
//
//                // Check if this currency is linked to the GL
//                Transactions representative = txns.get(0);
//                GlMaintenance gl = representative.getGlMaintenance();
//                if (gl != null && gl.getCurrencies() != null) {
//                    boolean isLinked = gl.getCurrencies().stream()
//                            .anyMatch(c -> c.getId().equals(currency.getId()));
//                    if (!isLinked) {
//                        log.warn("Currency {} is not linked to GL {}. Skipping balance extraction for this currency.",
//                                currencyName, gl.getGlNumber());
//                        continue;
//                    }
//                }
//
//                results.add(buildGLBalance(txns, sourceType, branch, currency));
//            }
//        }
//
//        return results;
//    }
//
//    private GLBalance buildGLBalance(List<Transactions> transactions, SourceType sourceType, Branch branch, Currency currency) {
//
//        for (Transactions tx : transactions) {
//            if (tx.getTranId() == null) {
//                throw new ResourceValidationException("Transaction ID (tranId) is missing for GL " + tx.getGlAccount() + " in branch " + branch.getBranchCode());
//            }
//        }
//
//        List<Transactions> sorted = transactions.stream()
//                .sorted(Comparator.comparing(Transactions::getTranId))
//                .toList();
//
//        Transactions first = sorted.get(0);
//        Transactions last = sorted.get(sorted.size() - 1);
//
//        Double openingBalance = first.getOpeningBalance() != null
//                ? first.getOpeningBalance().doubleValue()
//                : null;
//
//        Double closingBalance = last.getRunningBalance() != null
//                ? last.getRunningBalance().doubleValue()
//                : (last.getClosingBalance() != null ? last.getClosingBalance().doubleValue() : null);
//
//        // Update each transaction's closing balance with the value found
//        for (Transactions tx : transactions) {
//            tx.setClosingBalance(BigDecimal.valueOf(closingBalance != null ? closingBalance : 0.0));
//        }
//
//        return GLBalance.builder()
//                .glAccount(first.getGlAccount())
//                .glMaintenance(first.getGlMaintenance())
//                .moduleType(first.getModuleType())
//                .session(first.getSession())
//                .reconDate(first.getReconDate())
//                .branchCode(branch.getBranchCode())
//                .openingBalance(openingBalance)
//                .closingBalance(closingBalance)
//                .sourceType(sourceType)
//                .currency(currency)
//                .build();
//    }
//}