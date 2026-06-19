package co.ke.emtechhousee.emtr.ReconEngine.branchhandler;

import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.Settlements.configurations.branches.Branch;
import co.ke.emtechhousee.emtr.Settlements.configurations.branches.BranchRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.Utils.GLBalances.Model.GLBalance;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceValidationException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class BalanceExtractor {

    private final BranchRepository branchRepository;

    public Map<Branch, GLBalance> extractBalancesPerBranch(ModuleType moduleType, List<Transactions> branchTransactions, SourceType sourceType) {

        List<Transactions> newTransactions = branchTransactions.stream()
                .filter(tx -> !tx.isCarriedForward())
                .toList();

        Set<String> branchCodes = newTransactions.stream()
                .map(Transactions::getBranch)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        Map<String, Branch> branchLookup = branchRepository.findByModuleTypeAndBranchCodeIn(moduleType, branchCodes)
                .stream()
                .collect(Collectors.toMap(
                        Branch::getBranchCode,
                        branch -> branch,
                        (existing, replacement) -> existing
                ));

        branchCodes.stream()
                .filter(code -> !branchLookup.containsKey(code))
                .findFirst()
                .ifPresent(code -> {
                    throw new ResourceValidationException(
                            String.format("Branch code '%s' is not maintained. " +
                                    "Please ensure all branch codes are configured before processing.", code)
                    );
                });

        Map<String, List<Transactions>> groupedByBranchCode = newTransactions.stream()
                .filter(tx -> tx.getBranch() != null)
                .collect(Collectors.groupingBy(Transactions::getBranch));

        return groupedByBranchCode.entrySet().stream()
                .collect(Collectors.toMap(
                        entry -> branchLookup.get(entry.getKey()),
                        entry -> buildGLBalance(entry.getValue(), sourceType, branchLookup.get(entry.getKey()))
                ));
    }

    private GLBalance buildGLBalance(List<Transactions> transactions, SourceType sourceType, Branch branch) {

        List<Transactions> sorted = transactions.stream()
                .filter(tx -> tx.getTranId() != null)
                .sorted(Comparator.comparing(Transactions::getTranId))
                .toList();

        if (sorted.isEmpty()) {
            return GLBalance.builder()
                    .branchCode(branch.getBranchCode())
                    .sourceType(sourceType)
                    .build();
        }

        Transactions first = sorted.getFirst();
        Transactions last = sorted.getLast();

        Double openingBalance = first.getOpeningBalance() != null
                ? first.getOpeningBalance().doubleValue()
                : null;

        Double closingBalance = last.getRunningBalance() != null
                ? last.getRunningBalance().doubleValue()
                : last.getClosingBalance().doubleValue();

        return GLBalance.builder()
                .glAccount(first.getGlAccount())
                .glMaintenance(first.getGlMaintenance())
                .moduleType(first.getModuleType())
                .session(first.getSession())
                .reconDate(first.getReconDate())
                .branchCode(branch.getBranchCode())
                .openingBalance(openingBalance)
                .closingBalance(closingBalance)
                .sourceType(sourceType)
                .build();
    }
}