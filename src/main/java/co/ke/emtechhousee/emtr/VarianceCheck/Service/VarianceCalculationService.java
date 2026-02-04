package co.ke.emtechhousee.emtr.VarianceCheck.Service;

import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.TransactionsRepository;
import co.ke.emtechhousee.emtr.ReconEngine.services.ReconLockRegistry;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.Repository.ReconStatusRepo;
import co.ke.emtechhousee.emtr.Utils.EntityResponse;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.ReconMgtRepo;
import co.ke.emtechhousee.emtr.VarianceCheck.DTO.VarianceCalculationDTO;
import co.ke.emtechhousee.emtr.VarianceCheck.Model.VarianceCalculation;
import co.ke.emtechhousee.emtr.VarianceCheck.Repository.VarianceCalculationRepo;
import co.ke.emtechhousee.emtr.exceptions.api.ApiException;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

@Service
@Slf4j
@RequiredArgsConstructor
public class VarianceCalculationService {
    private final VarianceCalculationRepo varianceCalculationRepo;
    private final TransactionsRepository transactionsRepository;
    private final GlMaintenanceRepository glMaintenanceRepository;
    private final ReconLockRegistry lockRegistry;
    private final ModuleTypeRepo moduleTypeRepo;
    private final ReconMgtRepo reconMgtRepo;
    private final ReconStatusRepo reconStatusRepo;

    private static final DecimalFormat AMOUNT_FORMATTER = new DecimalFormat("#,##0.00");

    @Transactional
    public EntityResponse<List<VarianceCalculationDTO>> computeVariance(Long moduleTypeId, String date) {
        ModuleType moduleType = validateModuleType(moduleTypeId);
        LocalDate reconDate = parseDate(date);

        if (!lockRegistry.tryAcquire(moduleTypeId)) {
            throw new IllegalStateException(
                    "A similar request is currently being processed. Please wait a few minutes."
            );
        }

        try {
            log.info("\n");
            log.info("==================== Computing Variance for {} Module for Date {} ====================", moduleType.getModuleName(), date);

            VarianceCheckConfig checkConfig = determineVarianceChecks(moduleType);

            List<GlMaintenance> glMaintenances = glMaintenanceRepository.findActiveReconciliationGlsManagedUnderModuleType(moduleTypeId);

            if (glMaintenances.isEmpty()) {
                log.warn("No active GLs found for module type: {}", moduleTypeId);
                return buildSuccessResponse(Collections.emptyList());
            }

            List<Long> glIds = glMaintenances.stream()
                    .map(GlMaintenance::getId)
                    .collect(Collectors.toList());

            Map<Long, TransactionData> transactionDataMap = fetchTransactionDataBulk(glIds, date, moduleTypeId, checkConfig);

            List<VarianceCalculation> varianceCalculationList = new ArrayList<>();
            List<VarianceCalculationDTO> varianceCalculationDTOList = new ArrayList<>();

            for (GlMaintenance glMaintenance : glMaintenances) {
                TransactionData txData = transactionDataMap.get(glMaintenance.getId());

                VarianceResult result = processGlVariance(glMaintenance, reconDate, moduleType, checkConfig, txData);

                varianceCalculationList.add(result.entity());
                varianceCalculationDTOList.add(result.dto());
            }

            saveVarianceResults(reconDate, glIds, varianceCalculationList);

            log.info("==================== Variance Computation Complete ====================");

            return buildSuccessResponse(varianceCalculationDTOList);

        } catch (Exception e) {
            log.error("Error computing variance for {} module for date {}",
                    moduleType.getModuleName(), date, e);
            throw e;
        } finally {
            lockRegistry.release(moduleTypeId);
        }
    }

    private Map<Long, TransactionData> fetchTransactionDataBulk(
            List<Long> glIds,
            String reconDate,
            Long moduleTypeId,
            VarianceCheckConfig checkConfig
    ) {

        Map<Long, TransactionData> dataMap = new HashMap<>();

        // TODO: Integrate with file reader
        Map<Long, List<Transactions>> sourceTransactionsByGl = new HashMap<>();
        Map<Long, List<Transactions>> destTransactionsByGl = new HashMap<>();

        if (checkConfig.hasSourceAndDest()) {
            List<String> statusesToCarryForward = reconStatusRepo.findReconStatusesToBeCarriedForward(moduleTypeId);
            List<Transactions> carriedForwardTxs = transactionsRepository.findByGlMaintenance_IdInAndStatusIn(glIds, statusesToCarryForward);

            // Group by GL ID
            Map<Long, List<Transactions>> carriedForwardByGl = carriedForwardTxs.stream()
                    .collect(Collectors.groupingBy(tx -> tx.getGlMaintenance().getId()));

            for (Long glId : glIds) {
                TransactionData data = new TransactionData();
                data.setSourceTransactions(sourceTransactionsByGl.getOrDefault(glId, Collections.emptyList()));
                data.setDestTransactions(destTransactionsByGl.getOrDefault(glId, Collections.emptyList()));
                data.setCarriedForwardTransactions(carriedForwardByGl.getOrDefault(glId, Collections.emptyList()));
                dataMap.put(glId, data);
            }
        }

        return dataMap;
    }

    private VarianceResult processGlVariance(
            GlMaintenance glMaintenance,
            LocalDate reconDate,
            ModuleType moduleType,
            VarianceCheckConfig checkConfig,
            TransactionData txData
    ) {

        log.info("\n");
        log.info("---------- Processing GL: {} ----------", glMaintenance.getGlName());

        VarianceCalculation entity = new VarianceCalculation();
        VarianceCalculationDTO dto = new VarianceCalculationDTO();

        initializeCommonFields(entity, dto, glMaintenance, reconDate);

        // TODO: Get actual balances from file reader & recon mgt
        BalanceData balanceData = fetchBalanceData(glMaintenance, reconDate);

        // Calculate source variance
        if (moduleType.getHasSourceBalance()) {
            processSourceVariance(
                    entity, dto, txData.getSourceTransactions(),
                    balanceData, checkConfig.isCheckSourceVariance()
            );
        }

        // Calculate destination variance
        if (moduleType.getHasDestBalance()) {
            processDestinationVariance(
                    entity, dto, txData.getDestTransactions(),
                    balanceData, checkConfig.isCheckDestVariance()
            );
        }

        // Calculate net variance (if both source and dest balances exist)
        if (moduleType.getHasSourceBalance() && moduleType.getHasDestBalance()) {
            processNetVariance(entity, dto, txData.getCarriedForwardTransactions());
        }

        return new VarianceResult(entity, dto);
    }

    private void processSourceVariance(
            VarianceCalculation entity,
            VarianceCalculationDTO dto,
            List<Transactions> sourceTransactions,
            BalanceData balanceData,
            boolean checkVariance
    ) {

        BigDecimal sourceClosingBal = balanceData.getCurrentSourceClosingBal();
        BigDecimal sourceCredits = sumTransactionAmounts(sourceTransactions, "C");
        BigDecimal sourceDebits = sumTransactionAmounts(sourceTransactions, "D");

        log.info("Source closing balance: {}", formatAmount(sourceClosingBal));
        log.info("Source credits sum: {}", formatAmount(sourceCredits));
        log.info("Source debits sum: {}", formatAmount(sourceDebits));

        entity.setCurrentSourceClosingBal(sourceClosingBal);
        entity.setCurrentSourceCredits(sourceCredits);
        entity.setCurrentSourceDebits(sourceDebits);

        dto.setCurrentSourceClosingBal(sourceClosingBal);
        dto.setCurrentSourceCredits(sourceCredits);
        dto.setCurrentSourceDebits(sourceDebits);

        // Check file integrity if previous balances exists
        if (checkVariance) {
            log.info("Checking Source File Integrity.....");

            BigDecimal prevClosingBal = balanceData.getPrevSourceClosingBal();
            entity.setPrevSourceClosingBal(prevClosingBal);
            dto.setPrevSourceClosingBal(prevClosingBal);

            //Confirm source transactions add up to provided closing balance
            BigDecimal expectedClosingBal = calculateExpectedBalance(prevClosingBal, sourceCredits, sourceDebits);

            BigDecimal variance = sourceClosingBal.subtract(expectedClosingBal);

            log.info("  Previous closing balance: {}", formatAmount(prevClosingBal));
            log.info("  Expected closing balance: {}", formatAmount(expectedClosingBal));
            log.info("  Actual closing balance provided: {}", formatAmount(sourceClosingBal));
            log.info("  Variance: {}", formatAmount(variance));

            entity.setSourceVariance(variance);
            dto.setSourceVariance(variance);
        }
    }

    private void processDestinationVariance(
            VarianceCalculation entity,
            VarianceCalculationDTO dto,
            List<Transactions> destTransactions,
            BalanceData balanceData,
            boolean checkVariance
    ) {

        BigDecimal destClosingBal = balanceData.getCurrentDestClosingBal();
        BigDecimal destCredits = sumTransactionAmounts(destTransactions, "C");
        BigDecimal destDebits = sumTransactionAmounts(destTransactions, "D");

        log.info("Destination closing balance: {}", formatAmount(destClosingBal));
        log.info("Destination credits: {}", formatAmount(destCredits));
        log.info("Destination debits: {}", formatAmount(destDebits));

        entity.setCurrentDestinationClosingBal(destClosingBal);
        entity.setCurrentDestinationCredits(destCredits);
        entity.setCurrentDestinationDebits(destDebits);

        dto.setCurrentDestinationClosingBal(destClosingBal);
        dto.setCurrentDestinationCredits(destCredits);
        dto.setCurrentDestinationDebits(destDebits);

        // Check file integrity if previous balances exists
        if (checkVariance) {
            log.info("Checking Destination File Integrity.....");

            BigDecimal prevClosingBal = balanceData.getPrevDestClosingBal();
            entity.setPrevDestinationClosingBal(prevClosingBal);
            dto.setPrevDestinationClosingBal(prevClosingBal);

            //Confirm destination transactions add up to provided closing balance
            BigDecimal expectedClosingBal = calculateExpectedBalance(prevClosingBal, destCredits, destDebits);

            BigDecimal variance = destClosingBal.subtract(expectedClosingBal);

            log.info("  Previous closing balance: {}", formatAmount(prevClosingBal));
            log.info("  Expected closing balance: {}", formatAmount(expectedClosingBal));
            log.info("  Actual closing balance provided: {}", formatAmount(destClosingBal));
            log.info("  Variance: {}", formatAmount(variance));

            entity.setDestinationVariance(variance);
            dto.setDestinationVariance(variance);
        }
    }

    private void processNetVariance(
            VarianceCalculation entity,
            VarianceCalculationDTO dto,
            List<Transactions> carriedForwardTxs
    ) {

        // Calculate carried forward amounts
        BigDecimal sourceCreditsCarriedFwd = sumTransactionAmounts(carriedForwardTxs, SourceType.SOURCE, "C");
        BigDecimal sourceDebitsCarriedFwd = sumTransactionAmounts(carriedForwardTxs, SourceType.SOURCE, "D");
        BigDecimal destCreditsCarriedFwd = sumTransactionAmounts(carriedForwardTxs, SourceType.DESTINATION, "C");
        BigDecimal destDebitsCarriedFwd = sumTransactionAmounts(carriedForwardTxs, SourceType.DESTINATION, "D");

        log.info("Transactions carried forward: {} (SC: {}, SD: {}, DC: {}, DD: {})",
                carriedForwardTxs.size(),
                formatAmount(sourceCreditsCarriedFwd),
                formatAmount(sourceDebitsCarriedFwd),
                formatAmount(destCreditsCarriedFwd),
                formatAmount(destDebitsCarriedFwd)
        );

        // Set carried forward amounts
        entity.setSourceCreditsCarriedForward(sourceCreditsCarriedFwd);
        entity.setSourceDebitsCarriedForward(sourceDebitsCarriedFwd);
        entity.setDestinationCreditsCarriedForward(destCreditsCarriedFwd);
        entity.setDestinationDebitsCarriedForward(destDebitsCarriedFwd);

        dto.setSourceCreditsCarriedForward(sourceCreditsCarriedFwd);
        dto.setSourceDebitsCarriedForward(sourceDebitsCarriedFwd);
        dto.setDestinationCreditsCarriedForward(destCreditsCarriedFwd);
        dto.setDestinationDebitsCarriedForward(destDebitsCarriedFwd);

        // Add carried forward to current amounts
        BigDecimal totalSourceCredits = entity.getCurrentSourceCredits().add(sourceCreditsCarriedFwd);
        BigDecimal totalSourceDebits = entity.getCurrentSourceDebits().add(sourceDebitsCarriedFwd);
        BigDecimal totalDestCredits = entity.getCurrentDestinationCredits().add(destCreditsCarriedFwd);
        BigDecimal totalDestDebits = entity.getCurrentDestinationDebits().add(destDebitsCarriedFwd);

        // Compute net variance
        BigDecimal netVariance = computeNetVariance(
                totalSourceCredits, totalSourceDebits,
                totalDestCredits, totalDestDebits,
                entity.getCurrentSourceClosingBal(),
                entity.getCurrentDestinationClosingBal()
        );

        entity.setNetComputedVariance(netVariance);
        dto.setNetComputedVariance(netVariance);
    }

    private BigDecimal computeNetVariance(
            BigDecimal sourceCredits,
            BigDecimal sourceDebits,
            BigDecimal destCredits,
            BigDecimal destDebits,
            BigDecimal sourceClosingBal,
            BigDecimal destClosingBal) {

        log.info("Processing Net Variance.....");

        BigDecimal adjustedSourceBal = invertSign(sourceClosingBal);

        log.info("Source closing balance used: {}", formatAmount(adjustedSourceBal));
        log.info("Destination closing balance used: {}", formatAmount(destClosingBal));

        // Calculate adjusted balances
        BigDecimal adjustedSourceClosingBal = adjustedSourceBal
                .add(sourceCredits)
                .subtract(sourceDebits);

        BigDecimal adjustedDestClosingBal = destClosingBal
                .add(destDebits)
                .subtract(destCredits);

        log.info("Adjusted source balance (closing balance + credits - debits): {}", formatAmount(adjustedSourceClosingBal));
        log.info("Adjusted destination balance (closing balance + debits - credits): {}", formatAmount(adjustedDestClosingBal));

        BigDecimal netVariance = adjustedSourceClosingBal
                .subtract(adjustedDestClosingBal)
                .setScale(2, RoundingMode.HALF_UP);

        log.info("Net variance (adjusted source balance - adjusted destination balance): {}", formatAmount(netVariance));

        return netVariance;
    }

    // ==================== Helper Methods ====================

    private ModuleType validateModuleType(Long moduleTypeId) {
        ModuleType moduleType = moduleTypeRepo.findById(moduleTypeId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "Module type not found!",
                        "MODULE_TYPE_NOT_FOUND"
                ));

        if (!moduleType.getVarianceCheck()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "Module not configured for variance computation!",
                    "MODULE_NOT_CONFIGURED_FOR_VARIANCE_CHECK"
            );
        }

        if (!moduleType.getHasSourceBalance() && !moduleType.getHasDestBalance()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "Module must have at least source or destination balance!",
                    "INVALID_MODULE_CONFIGURATION"
            );
        }

        return moduleType;
    }

    private LocalDate parseDate(String date) {
        try {
            return LocalDate.parse(date);
        } catch (Exception e) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "Invalid date format. Use ISO format: yyyy-MM-dd",
                    "INVALID_DATE_FORMAT"
            );
        }
    }

    private VarianceCheckConfig determineVarianceChecks(ModuleType moduleType) {
        boolean checkSource = false;
        boolean checkDest = false;

        // TODO: Consider onboarded closing balances in case no completed recon is found
//        if (reconMgtRepo.findTopByModuleTypeIdAndStatusTrueOrderByReconDateDesc(moduleType.getId()).isPresent()) {
//            checkSource = moduleType.getHasSourceBalance();
//            checkDest = moduleType.getHasDestBalance();
//        }

        return new VarianceCheckConfig(
                checkSource,
                checkDest,
                moduleType.getHasSourceBalance() && moduleType.getHasDestBalance()
        );
    }

    private void initializeCommonFields(
            VarianceCalculation entity,
            VarianceCalculationDTO dto,
            GlMaintenance glMaintenance,
            LocalDate reconDate
    ) {

        entity.setReconDate(reconDate);
        entity.setGlMaintenance(glMaintenance);

        dto.setReconDate(reconDate);
        dto.setGlName(glMaintenance.getGlName());
        dto.setGlNumber(glMaintenance.getGlNumber());
        dto.setStatementAccountNumber(glMaintenance.getStatementAccountNumber());
        dto.setCurrency(glMaintenance.getCurrency().getCurrencyName());
    }

    private BalanceData fetchBalanceData(GlMaintenance glMaintenance, LocalDate reconDate) {
        // TODO: Implement actual balance fetching from file reader & recon mgt
        return new BalanceData(
                BigDecimal.ZERO, // currentSourceClosingBal
                BigDecimal.ZERO, // currentDestClosingBal
                BigDecimal.ZERO, // prevSourceClosingBal
                BigDecimal.ZERO  // prevDestClosingBal
        );
    }

    private BigDecimal calculateExpectedBalance(
            BigDecimal previousBalance,
            BigDecimal credits,
            BigDecimal debits) {
        return previousBalance
                .add(credits)
                .subtract(debits)
                .setScale(2, RoundingMode.HALF_UP);
    }

    private BigDecimal invertSign(BigDecimal balance) {
        int comparison = balance.compareTo(BigDecimal.ZERO);
        if (comparison < 0) {
            return balance.abs();
        } else if (comparison > 0) {
            return balance.negate();
        }
        return balance;
    }

    private BigDecimal sumTransactionAmounts(List<Transactions> transactions, String tranType) {
        return transactions.stream()
                .filter(tx -> tranType.equalsIgnoreCase(tx.getTranType()))
                .map(Transactions::getTranAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private BigDecimal sumTransactionAmounts(
            List<Transactions> transactions,
            SourceType sourceType,
            String tranType) {
        return transactions.stream()
                .filter(tx -> sourceType.equals(tx.getSource()) &&
                        tranType.equalsIgnoreCase(tx.getTranType()))
                .map(Transactions::getTranAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private void saveVarianceResults(
            LocalDate reconDate,
            List<Long> glIds,
            List<VarianceCalculation> calculations) {

        varianceCalculationRepo.deleteByReconDateAndGlMaintenance_IdIn(reconDate, glIds);

        varianceCalculationRepo.saveAll(calculations);

        log.info("Saved {} variance calculation(s)", calculations.size());
    }

    private String formatAmount(BigDecimal value) {
        return AMOUNT_FORMATTER.format(value);
    }

    private EntityResponse<List<VarianceCalculationDTO>> buildSuccessResponse(List<VarianceCalculationDTO> data) {
        EntityResponse<List<VarianceCalculationDTO>> response = new EntityResponse<>();
        response.setMessage("Variance Calculation Completed Successfully");
        response.setStatusCode(HttpStatus.OK.value());
        response.setEntity(data);
        return response;
    }

    public EntityResponse<Map<String, Object>> fetchVarianceComputationsByDate(
            Pageable pageable,
            Long moduleTypeId,
            String date
    ) {

        LocalDate reconDate = parseDate(date);
        List<Long> glIds = glMaintenanceRepository.findActiveReconciliationGlIdsManagedUnderModuleType(moduleTypeId);

        Page<VarianceCalculationDTO> page = varianceCalculationRepo.findDtoByReconDateAndGlIds(pageable, reconDate, glIds);

        return buildPageResponse(page);
    }

    public EntityResponse<Map<String, Object>> fetchAllVarianceComputations(
            Pageable pageable,
            Long moduleTypeId
    ) {

        List<Long> glIds = glMaintenanceRepository.findActiveReconciliationGlIdsManagedUnderModuleType(moduleTypeId);

        Page<VarianceCalculationDTO> page = varianceCalculationRepo.findDtoByGlIds(pageable, glIds);

        return buildPageResponse(page);
    }

    private EntityResponse<Map<String, Object>> buildPageResponse(Page<VarianceCalculationDTO> page) {

        Map<String, Object> response = new HashMap<>();
        response.put("data", page.getContent());
        response.put("currentPage", page.getNumber());
        response.put("totalItems", page.getTotalElements());
        response.put("totalPages", page.getTotalPages());

        EntityResponse<Map<String, Object>> entityResponse = new EntityResponse<>();
        entityResponse.setMessage("Variance Computations Fetched Successfully");
        entityResponse.setStatusCode(HttpStatus.OK.value());
        entityResponse.setEntity(response);

        return entityResponse;
    }

    // ==================== Inner Classes ====================

    private static class VarianceCheckConfig {
        @Getter
        private final boolean checkSourceVariance;
        @Getter
        private final boolean checkDestVariance;
        private final boolean hasSourceAndDest;

        public VarianceCheckConfig(boolean checkSource, boolean checkDest, boolean hasBoth) {
            this.checkSourceVariance = checkSource;
            this.checkDestVariance = checkDest;
            this.hasSourceAndDest = hasBoth;
        }

        public boolean hasSourceAndDest() { return hasSourceAndDest; }
    }

    @Getter
    private static class TransactionData {
        private List<Transactions> sourceTransactions = Collections.emptyList();
        private List<Transactions> destTransactions = Collections.emptyList();
        private List<Transactions> carriedForwardTransactions = Collections.emptyList();

        public void setSourceTransactions(List<Transactions> txs) { this.sourceTransactions = txs; }

        public void setDestTransactions(List<Transactions> txs) { this.destTransactions = txs; }

        public void setCarriedForwardTransactions(List<Transactions> txs) {
            this.carriedForwardTransactions = txs;
        }
    }

    @Getter
    private static class BalanceData {
        private final BigDecimal currentSourceClosingBal;
        private final BigDecimal currentDestClosingBal;
        private final BigDecimal prevSourceClosingBal;
        private final BigDecimal prevDestClosingBal;

        public BalanceData(BigDecimal curSource, BigDecimal curDest,
                           BigDecimal prevSource, BigDecimal prevDest) {
            this.currentSourceClosingBal = curSource;
            this.currentDestClosingBal = curDest;
            this.prevSourceClosingBal = prevSource;
            this.prevDestClosingBal = prevDest;
        }

    }

    private record VarianceResult(VarianceCalculation entity, VarianceCalculationDTO dto) {}
}