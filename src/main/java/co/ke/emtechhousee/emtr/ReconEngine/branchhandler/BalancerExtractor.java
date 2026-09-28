package co.ke.emtechhousee.emtr.ReconEngine.branchhandler;

import co.ke.emtechhousee.emtr.ReconEngine.branchhandler.models.ReconBranches;
import co.ke.emtechhousee.emtr.ReconEngine.branchhandler.repository.ReconBranchesRepository;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.StandardConfigs.CurrencyConfigs.Models.Currency;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.repository.FileConfigRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleSession;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.Utils.GLBalances.Model.GLBalance;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.components.TransactionFilePreview;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceValidationException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class BalancerExtractor {

    private final ReconBranchesRepository reconBranchesRepository;
    private final FileConfigRepository fileConfigRepository;
    private final TransactionFilePreview transactionFilePreview;

    public List<GLBalance> getSummed(ModuleType moduleType, List<Transactions> transactions, SourceType sourceType, Long glId, ModuleSession session, Date reconDate) {

        if (transactions == null || transactions.isEmpty()) {
            return Collections.emptyList();
        }

        List<GLBalance> branchBalances = extractBalancesPerBranch(moduleType, transactions, sourceType);

        if (branchBalances.isEmpty()) {
            return Collections.emptyList();
        }

        if (glId != null) {
            branchBalances = branchBalances.stream()
                    .filter(balance -> balance.getGlMaintenance() != null && Objects.equals(balance.getGlMaintenance().getId(), glId)).toList();

            if (branchBalances.isEmpty()) {
                return Collections.emptyList();
            }
        }

        Map<Long, List<GLBalance>> groupedByGl = branchBalances.stream().collect(Collectors.groupingBy(b -> b.getGlMaintenance().getId()));

        List<GLBalance> results = new ArrayList<>();

        for (Map.Entry<Long, List<GLBalance>> entry : groupedByGl.entrySet()) {
            List<GLBalance> glBalances = entry.getValue();
            GlMaintenance gl = glBalances.getFirst().getGlMaintenance();

            BigDecimal totalOpening = BigDecimal.ZERO;
            BigDecimal totalClosing = BigDecimal.ZERO;

            for (GLBalance balance : glBalances) {
                totalOpening = totalOpening.add(BigDecimal.valueOf(Optional.ofNullable(balance.getOpeningBalance()).orElse(0.0)));
                totalClosing = totalClosing.add(BigDecimal.valueOf(Optional.ofNullable(balance.getClosingBalance()).orElse(0.0)));

            }

            GLBalance aggregated = GLBalance.builder()
                    .glAccount(gl.getGlNumber())
                    .glMaintenance(gl)
                    .moduleType(moduleType)
                    .session(glBalances.getFirst().getSession())
                    .reconDate(glBalances.getFirst().getReconDate())
                    .openingBalance(totalOpening.doubleValue())
                    .closingBalance(totalClosing.doubleValue())
                    .sourceType(sourceType)
                    .fileType(glBalances.getFirst().getFileType())
                    .tag(resolveBalanceTag(glBalances.getFirst().getFileConfig(), reconDate, session))
                    .fileConfig(glBalances.getFirst().getFileConfig())
                    .build();



            results.add(aggregated);
        }

        return results;
    }
    public List<GLBalance> extractBalancesPerBranch(ModuleType moduleType, List<Transactions> branchTransactions, SourceType sourceType) {

        List<Transactions> considerableTransactions = branchTransactions.stream()
                .filter(txn -> !txn.isCarriedForward())
                .toList();

        if (considerableTransactions.isEmpty()) {
            return Collections.emptyList();
        }

        Map<Long, GlMaintenance> glsInTxns = considerableTransactions.stream()
                .map(Transactions::getGlMaintenance)
                .filter(Objects::nonNull)
                .collect(Collectors.toMap(
                        GlMaintenance::getId,
                        gl -> gl,
                        (existing, duplicate) -> existing
                ));

        if (glsInTxns.isEmpty()) {
            throw new ResourceValidationException(
                    "No GL maintenance found on transactions for module: "
                            + moduleType.getModuleName()
                            + ". Ensure all transactions have a GL mapped before processing.");
        }

        Set<Long> glIds = glsInTxns.keySet();
        List<ReconBranches> reconBranchesByGlIds = reconBranchesRepository.findReconBranchesEntitiesByGlIds(glIds);

        Map<Long, Set<String>> allowedBranchCodesByGlId = new HashMap<>();
        Map<String, ReconBranches> branchEntityByCode = new HashMap<>();

        for (ReconBranches rb : reconBranchesByGlIds) {
            String normalizedCode = rb.getBranchCode().trim().toUpperCase();
            branchEntityByCode.putIfAbsent(normalizedCode, rb);
            for (GlMaintenance gl : rb.getGlMaintenances()) {
                if (glIds.contains(gl.getId())) {
                    allowedBranchCodesByGlId
                            .computeIfAbsent(gl.getId(), k -> new HashSet<>())
                            .add(normalizedCode);
                }
            }
        }

        Map<Long, Set<String>> allowedCurrencyNamesByGlId = glsInTxns.values().stream()
                .collect(Collectors.toMap(
                        GlMaintenance::getId,
                        gl -> {
                            if (gl.getCurrencies() == null || gl.getCurrencies().isEmpty()) {
                                return Collections.emptySet();
                            }
                            return gl.getCurrencies().stream()
                                    .map(c -> c.getCurrencyName().trim().toUpperCase())
                                    .collect(Collectors.toSet());
                        }
                ));

        List<String> violations = new ArrayList<>();

        for (Transactions tx : considerableTransactions) {
            GlMaintenance gl = tx.getGlMaintenance();
            String rawBranch   = tx.getBranch();
            String rawCurrency = getCurrency(tx, gl, rawBranch); // throws immediately on null/blank

            String branchCode   = rawBranch.trim().toUpperCase();
            String currencyName = rawCurrency.trim().toUpperCase();
            String glRef        = gl.getGlNumber() + " (" + gl.getGlName() + ")";

            Set<String> allowedBranches   = allowedBranchCodesByGlId.getOrDefault(gl.getId(), Collections.emptySet());
            Set<String> allowedCurrencies = allowedCurrencyNamesByGlId.getOrDefault(gl.getId(), Collections.emptySet());

            if (!allowedBranches.contains(branchCode)) {
                violations.add("Branch '" + branchCode
                        + "' is not configured to transact GL " + glRef
                        + ". Link this branch to the GL in Branch Management.");
            }

            if (!allowedCurrencies.isEmpty() && !allowedCurrencies.contains(currencyName)) {
                violations.add("Currency '" + currencyName
                        + "' is not configured for GL " + glRef
                        + ". Allowed: " + allowedCurrencies
                        + ". Update the GL currency configuration before processing.");
            }
        }

        if (!violations.isEmpty()) {
            throw new ResourceValidationException(
                    "Transaction validation failed — configuration mismatches detected. " +
                            "Resolve all issues before reprocessing. Details → "
                            + String.join(" | ", violations));
        }

        log.info("Branch and currency validation passed: {} transaction(s) across {} GL(s) for moduleType={}.",
                considerableTransactions.size(), glIds.size(), moduleType.getModuleName());

        Map<Long, Map<String, Map<String, List<Transactions>>>> grouped = new LinkedHashMap<>();
        for (Transactions tx : considerableTransactions) {
            grouped
                    .computeIfAbsent(tx.getGlMaintenance().getId(), k -> new LinkedHashMap<>())
                    .computeIfAbsent(tx.getBranch().trim().toUpperCase(), k -> new LinkedHashMap<>())
                    .computeIfAbsent(tx.getTransactionCurrency().trim().toUpperCase(), k -> new ArrayList<>())
                    .add(tx);
        }

        int estimatedSize = grouped.values().stream()
                .mapToInt(bMap -> bMap.values().stream().mapToInt(Map::size).sum())
                .sum();
        List<GLBalance> results = new ArrayList<>(estimatedSize);

        for (Map.Entry<Long, Map<String, Map<String, List<Transactions>>>> glEntry : grouped.entrySet()) {
            GlMaintenance gl = glsInTxns.get(glEntry.getKey());

            Map<String, Currency> currencyLookup = gl.getCurrencies().stream()
                    .collect(Collectors.toMap(
                            c -> c.getCurrencyName().trim().toUpperCase(),
                            c -> c,
                            (existing, duplicate) -> existing
                    ));

            for (Map.Entry<String, Map<String, List<Transactions>>> branchEntry : glEntry.getValue().entrySet()) {
                String branchCode       = branchEntry.getKey();
                ReconBranches branch    = branchEntityByCode.get(branchCode); // non-null — validated above

                for (Map.Entry<String, List<Transactions>> currencyEntry : branchEntry.getValue().entrySet()) {
                    String currencyName     = currencyEntry.getKey();
                    List<Transactions> txns = currencyEntry.getValue();

                    Currency currency = currencyLookup.get(currencyName);
                    if (currency == null) {
                        throw new ResourceValidationException(
                                "Currency '" + currencyName + "' passed validation but could not be " +
                                        "resolved from GL '" + gl.getGlNumber() + "'. Data consistency error.");
                    }

                    results.add(buildGLBalance(txns, sourceType, gl, branch, currency, moduleType));
                }
            }
        }

        log.info("Built {} GL balance(s) for moduleType={} sourceType={}.",
                results.size(), moduleType.getModuleName(), sourceType);

        return results;
    }

    private static @NonNull String getCurrency(Transactions tx, GlMaintenance gl, String rawBranch) {
        String rawCurrency  = tx.getTransactionCurrency();

        if (gl == null) {
            throw new ResourceValidationException(
                    "Transaction with RRN '" + tx.getRrn() + "' has no GL mapped. " +
                            "Ensure all transactions carry a GL before processing.");
        }
        if (rawBranch == null || rawBranch.isBlank()) {
            throw new ResourceValidationException(
                    "Transaction with RRN '" + tx.getRrn() + "' on GL '"
                            + gl.getGlNumber() + "' has no branch code. " +
                            "Ensure all transactions carry a branch code before processing.");
        }
        if (rawCurrency == null || rawCurrency.isBlank()) {
            throw new ResourceValidationException(
                    "Transaction with RRN '" + tx.getRrn() + "' on GL '"
                            + gl.getGlNumber() + "' branch '" + rawBranch
                            + "' has no transaction currency. " +
                            "Ensure all transactions carry a currency before processing.");
        }
        return rawCurrency;
    }

    private FileConfig resolveFileConfig(GlMaintenance gl, SourceType sourceType, ModuleSession session) {
        List<FileConfig> configs = session != null
                ? fileConfigRepository.findAllByGlMaintenanceIdAndSourceTypeAndSession_IdAndStatusOrderByIdAsc(gl.getId(), sourceType, session.getId(), true)
                : fileConfigRepository.findAllByGlMaintenanceIdAndSourceTypeAndSessionIsNullAndStatus(gl.getId(), sourceType, true);

        if (configs == null || configs.isEmpty()) {
            configs = fileConfigRepository.findAllByGlMaintenanceIdAndSourceTypeAndSessionIsNullAndStatus(gl.getId(), sourceType, true);
        }

        if (configs == null || configs.isEmpty()) {
            configs = fileConfigRepository.findAllByGlMaintenanceIdAndSourceType(gl.getId(), sourceType);
        }

        return configs == null || configs.isEmpty()
                ? null
                : configs.stream()
                .filter(Objects::nonNull)
                .min(Comparator.comparing(FileConfig::getId, Comparator.nullsLast(Long::compareTo)))
                .orElse(null);
    }

    private String resolveBalanceTag(FileConfig fileConfig, Date reconDate, ModuleSession session) {
        if (fileConfig == null || fileConfig.getFileName() == null || fileConfig.getFileName().isBlank()) {
            return null;
        }

        String reconDateStr = reconDate == null ? null : new SimpleDateFormat("yyyy-MM-dd").format(reconDate);
        String sessionName = session == null ? null : session.getSessionName();

        if (reconDateStr == null) {
            return fileConfig.getFileName();
        }

        return transactionFilePreview.resolveFileName(fileConfig.getFileName(), reconDateStr, sessionName);
    }

    private GLBalance buildGLBalance(List<Transactions> transactions, SourceType sourceType, GlMaintenance gl, ReconBranches branch, Currency currency, ModuleType moduleType) {

        for (Transactions tx : transactions) {
            if (tx.getTranId() == null) {
                throw new ResourceValidationException(
                        "Transaction ID (tranId) is missing for GL '" + gl.getGlNumber()
                                + "' branch '" + branch.getName()
                                + "' currency '" + currency.getCurrencyName() + "'. "
                                + "Ensure all transactions carry a tranId before processing.");
            }
        }

        List<Transactions> sorted = transactions.stream().sorted(Comparator.comparing(Transactions::getTranId)).toList();

        Transactions first = sorted.getFirst();
        Transactions last  = sorted.getLast();
        ModuleSession session = first.getSession();
        FileConfig fileConfig = resolveFileConfig(gl, sourceType, session);
        String tag = resolveBalanceTag(fileConfig, first.getReconDate(), session);

        if (first.getOpeningBalance() == null) {
            throw new ResourceValidationException(
                    "Opening balance is missing for GL '" + gl.getGlNumber());
        }

        if (last.getRunningBalance() == null) {
            throw new ResourceValidationException(
                    "Running balance is missing for GL '" + gl.getGlNumber());
        }

        double openingBalance = first.getOpeningBalance().doubleValue();
        double closingBalance = last.getRunningBalance().doubleValue();

        BigDecimal closingAsBigDecimal = BigDecimal.valueOf(closingBalance);
        for (Transactions tx : transactions) {
            tx.setClosingBalance(closingAsBigDecimal);
        }

        return GLBalance.builder()
                .glAccount(first.getGlAccount())
                .glMaintenance(gl)
                .moduleType(moduleType)
                .session(session)
                .reconDate(first.getReconDate())
                .branch(branch)
                .currency(currency)
                .openingBalance(openingBalance)
                .closingBalance(closingBalance)
                .sourceType(sourceType)
                .fileType(fileConfig != null && fileConfig.getFileType() != null ? fileConfig.getFileType().name() : null)
                .tag(tag)
                .fileConfig(fileConfig)
                .build();
    }
}
