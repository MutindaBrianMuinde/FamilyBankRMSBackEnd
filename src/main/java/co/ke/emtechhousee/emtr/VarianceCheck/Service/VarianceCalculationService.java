package co.ke.emtechhousee.emtr.VarianceCheck.Service;

import co.ke.emtechhousee.emtr.Auditing.AuditTrail.AuditTrailProvider;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventStatus;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventType;
import co.ke.emtechhousee.emtr.ReconEngine.enums.PreConditionAction;
import co.ke.emtechhousee.emtr.ReconEngine.helperClasses.ReconHelperMethods;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.TransactionsRepository;
import co.ke.emtechhousee.emtr.ReconEngine.services.recon.ReconLockRegistry;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.repository.FileConfigRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.enums.ReconType;
import co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.Repository.ReconStatusRepo;
import co.ke.emtechhousee.emtr.Utils.EntityResponse;
import co.ke.emtechhousee.emtr.Utils.GLBalances.Model.GLBalance;
import co.ke.emtechhousee.emtr.Utils.GLBalances.Repo.GLBalanceRepository;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.NostroFileReader.service.NostroFileReader;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.Balances;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.FileProcessingResult;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.TransactionRecord;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.nostro.NostroStmtReaderOutput;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.components.TransactionFilePreview;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.NostroFileReader.repo.NostroFileColumnConfigRepo;
import co.ke.emtechhousee.emtr.VarianceCheck.DTO.*;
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

import javax.annotation.processing.FilerException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.ParseException;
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
    private final ReconStatusRepo reconStatusRepo;
    private final NostroFileReader nostroFileReader;
    private final TransactionFilePreview transactionFilePreview;
    private final FileConfigRepository fileConfigRepository;
    private final TransactionsCacheService transactionsCacheService;
    private final AuditTrailProvider audit;
    private final GLBalanceRepository glBalanceRepository;
    private final ReconHelperMethods reconHelperMethods;
    private final NostroFileColumnConfigRepo nostroFileColumnConfigRepo;

    private static final DecimalFormat AMOUNT_FORMATTER = new DecimalFormat("#,##0.00");

    @Transactional
    public EntityResponse<List<VarianceCalculationDTO>> computeVariance(
            Long moduleTypeId,
            String date
    ) throws FilerException, ParseException {
        ModuleType moduleType = validateModuleType(moduleTypeId);

        //Perform date checks
        Date parsedReconDate = reconHelperMethods.parseReconDate(date);
        EntityResponse<List<VarianceCalculationDTO>> validationResponse = reconHelperMethods
                .validatePreconditions(parsedReconDate, moduleType, null, PreConditionAction.VARIANCE_CHECK);
        if (validationResponse != null) return validationResponse;

        LocalDate reconDate = parseDate(date);
        long lockKey = ReconHelperMethods.buildLockKey(moduleTypeId);

        if (lockRegistry.tryAcquire(lockKey)) {
            throw new IllegalStateException(
                    "A similar request is currently being processed. Please wait a few minutes."
            );
        }

        try {
            log.info("\n");
            log.info("==================== Computing Variance for {} Module for Date {} ====================", moduleType.getModuleName(), date);

            List<GlMaintenance> glMaintenances = glMaintenanceRepository.findActiveReconciliationGlsManagedUnderModuleType(moduleTypeId);

            if (glMaintenances.isEmpty()) {
                log.warn("No active GLs found for module type: {}", moduleTypeId);
                return buildSuccessResponse(Collections.emptyList());
            }

            VarianceCheckConfig checkConfig = determineVarianceChecks(moduleType, glMaintenances.get(0).getId());

            Set<Long> glIds = glMaintenances.stream()
                    .map(GlMaintenance::getId)
                    .collect(Collectors.toSet());

            ReconDataDTO reconDataDTO = fetchTransactionsAndBalancesBulk(
                    glMaintenances, glIds, date, moduleType
            );

            //Check if there are missing/duplicate sq numbers (Nostros only)
            Optional<NostroStmtReaderOutput> nostroStmtReaderOutput = reconDataDTO.nostroStmtReaderOutput();
            if (nostroStmtReaderOutput.isPresent()) {
                NostroStmtReaderOutput readerOutput = nostroStmtReaderOutput.get();
                checkForMissingOrDuplicateNostroStmtFiles(readerOutput);
            }

            Map<Long, ReconData> reconDataMap = reconDataDTO.reconDataMap();

            List<VarianceCalculation> varianceCalculationList = new ArrayList<>();
            List<VarianceCalculationDTO> varianceCalculationDTOList = new ArrayList<>();

            for (GlMaintenance glMaintenance : glMaintenances) {
                ReconData reconData = reconDataMap.get(glMaintenance.getId());

                VarianceResult result = processGlVariance(
                        glMaintenance, reconDate, moduleType, checkConfig,
                        reconData, nostroStmtReaderOutput
                );

                varianceCalculationList.add(result.entity());
                varianceCalculationDTOList.add(result.dto());
            }

            saveVarianceResults(reconDate, glIds, varianceCalculationList);

            //Cache Transactions and Balances for Recon Engine
            transactionsCacheService.putReconData(moduleTypeId, reconDataMap);

            log.info("==================== Variance Computation Complete ====================");

            audit.log("VARIANCE_CHECK",
                    AuditEventType.CREATE,
                    AuditEventStatus.SUCCESS,
                    null,
                    String.format("Computed variance for %s module for date %s",
                            moduleType.getModuleName(),
                            date));

            return buildSuccessResponse(varianceCalculationDTOList);

        } catch (Exception e) {
            log.error("Error computing variance for {} module for date {}",
                    moduleType.getModuleName(), date, e);

            audit.log("VARIANCE_CHECK",
                    AuditEventType.CREATE,
                    AuditEventStatus.FAILED,
                    null,
                    String.format("Failed to compute variance for %s module for date %s",
                            moduleType.getModuleName(),
                            date));
            throw e;
        } finally {
            lockRegistry.release(lockKey);
        }
    }

    public void performVarianceCalculationDeletion(GlMaintenance glMaintenance, LocalDate reconDate) {
        log.info("Variance calculation deletion recon Date {}  glid {} ",reconDate,glMaintenance.getId());
        varianceCalculationRepo.deleteByReconDateGreaterThanEqualAndGlMaintenance_Id(
                reconDate, glMaintenance.getId());

    }

    private static void checkForMissingOrDuplicateNostroStmtFiles(NostroStmtReaderOutput readerOutput) {
        List<String> errors = new ArrayList<>();

        //Missing files
        readerOutput.missingFileSqNumbers().forEach((account, sqNums) -> {
            if (!sqNums.isEmpty()) {
                String sqNumbers = sqNums.stream()
                        .map(String::valueOf)
                        .collect(Collectors.joining(", "));

                errors.add(
                        "Stmt Files With Sequence Number(s) " + sqNumbers +
                                " Not Found For Account " + account
                );
            }
        });

        //Duplicate files
        readerOutput.duplicateFileSqNumbers().forEach((account, sqMap) ->
                sqMap.forEach((sqNumber, files) -> {
                    if (files.size() > 1) {
                        errors.add(
                                "Stmt Files " + String.join(", ", files) +
                                        " For Account " + account +
                                        " Have Duplicate Sequence Number (" + sqNumber + ")"
                        );
                    }
                })
        );

        if (!errors.isEmpty()) {

            String errorMessage = String.join(System.lineSeparator(), errors);

            log.error(errorMessage);

            throw new ApiException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    errorMessage,
                    "NOSTRO_STMT_FILE_VALIDATION_FAILED"
            );
        }
    }

    private ReconDataDTO fetchTransactionsAndBalancesBulk(
            List<GlMaintenance> glMaintenances,
            Set<Long> glIds,
            String reconDateString,
            ModuleType moduleType
    ) throws FilerException {

        log.info("\n");
        log.info("---------- Fetching Transactions And Balances In Bulk ----------");

        Map<Long, ReconData> reconDataMap = new HashMap<>();

        Map<Long, List<TransactionRecord>> sourceTransactionsByGl = new HashMap<>();
        Map<Long, List<TransactionRecord>> destTransactionsByGl = new HashMap<>();
        Map<Long, BalanceData> balancesByGl = new HashMap<>();

        boolean isCoreCombined = moduleType.getIsCoreCombinedFiles();
        boolean isThirdPartyCombined = moduleType.getIsThirdPartyCombinedFiles();

        // Fetch Source Records and Balances
        fetchSourceRecords(
                glMaintenances, glIds, reconDateString, isCoreCombined,
                sourceTransactionsByGl, balancesByGl, moduleType
        );

        // Fetch Destination Records and Balances
        Optional<NostroStmtReaderOutput> nostroStmtReaderOutput = fetchDestinationRecords(
                glMaintenances, glIds, reconDateString, isThirdPartyCombined,
                destTransactionsByGl, balancesByGl, moduleType
        );


        // Fetch Txs Carried Forward
        log.info("Fetching records to be carried forward");

        List<String> statusesToCarryForward = reconStatusRepo.findReconStatusesToBeCarriedForward(moduleType.getId());
        List<Transactions> carriedForwardTxs = statusesToCarryForward.isEmpty()
                ? new ArrayList<>()
                : transactionsRepository.findByGlMaintenance_IdInAndStatusIn(glIds, statusesToCarryForward);

        Map<Long, List<Transactions>> carriedForwardByGl = carriedForwardTxs.stream()
                .collect(Collectors.groupingBy(tx -> tx.getGlMaintenance().getId()));

        log.info("Done fetching records to be carried forward");


        // Construct TransactionData then ReconData For Each GL
        for (Long glId : glIds) {
            TransactionData txData = new TransactionData();
            txData.setSourceTransactions(sourceTransactionsByGl.getOrDefault(glId, Collections.emptyList()));
            txData.setDestTransactions(destTransactionsByGl.getOrDefault(glId, Collections.emptyList()));
            txData.setCarriedForwardTransactions(carriedForwardByGl.getOrDefault(glId, Collections.emptyList()));

            ReconData reconData = new ReconData();
            reconData.setTransactionData(txData);
            reconData.setBalanceData(balancesByGl.get(glId));

            reconDataMap.put(glId, reconData);
        }

        log.info("---------- Done Fetching Transactions And Balances In Bulk ----------");

        return new ReconDataDTO(reconDataMap, nostroStmtReaderOutput);
    }

    private void fetchSourceRecords(
            List<GlMaintenance> glMaintenances,
            Set<Long> glIds,
            String reconDateString,
            boolean isCoreCombined,
            Map<Long, List<TransactionRecord>> sourceTransactionsByGl,
            Map<Long, BalanceData> balancesByGl,
            ModuleType moduleType
    ) throws FilerException {

        if (isCoreCombined) {

            //Todo: Get rid of this if block

            log.info("Fetching combined source records");

            Optional<Long> glIdWithConfiguredFile = fileConfigRepository.findFirstGlMaintenanceIdBySourceType(
                    glIds, SourceType.SOURCE
            );
            if (glIdWithConfiguredFile.isEmpty()) {
                throw new IllegalStateException(
                        "Ensure at least one source file has been configured in this module"
                );
            }

            FileProcessingResult fileProcessingResult = transactionFilePreview.processReconciliationFileWithBalances(
                    SourceType.SOURCE, glIdWithConfiguredFile.get(), reconDateString, null, moduleType
            );

            //Transactions
            List<TransactionRecord> combinedSourceRecords = Optional.of(fileProcessingResult.getTransactions())
                    .orElse(Collections.emptyList());
            mapTransactionsToGl(combinedSourceRecords, glMaintenances, sourceTransactionsByGl, "source");

            log.info("Done fetching combined source records");

        } else {

            log.info("Fetching source records");

            for (Long glId : glIds) {
                FileProcessingResult fileProcessingResult = transactionFilePreview.processReconciliationFileWithBalances(
                        SourceType.SOURCE, glId, reconDateString, null, moduleType
                );

                //Transactions
                List<TransactionRecord> sourceRecords = Optional.of(fileProcessingResult.getTransactions())
                        .orElse(Collections.emptyList());
                sourceTransactionsByGl.put(glId, sourceRecords);

                //Balances
                Balances balances = fileProcessingResult.getBalances();

                boolean noRecordsPresent = sourceRecords.isEmpty() && balances != null;
                boolean openingBalIsEmpty = noRecordsPresent && (
                        balances.getOpeningBalance() == null || balances.getOpeningBalance() == 0
                );
                boolean closingBalIsEmpty = noRecordsPresent && (
                        balances.getClosingBalance() == null || balances.getClosingBalance() == 0
                );

                if (openingBalIsEmpty && closingBalIsEmpty) {
                    glBalanceRepository.findLastBalanceBySourceType(glId, SourceType.SOURCE).ifPresent(glBalance -> {
                        if (!Objects.isNull(glBalance.getClosingBalance())) {
                            balances.setOpeningBalance(glBalance.getClosingBalance());
                            balances.setClosingBalance(glBalance.getClosingBalance());
                        }
                    });
                }

                balancesByGl.computeIfAbsent(glId, k -> new BalanceData()).setSourceBalances(balances);
            }

            log.info("Done fetching source records");
        }
    }

    private Optional<NostroStmtReaderOutput> fetchDestinationRecords(
            List<GlMaintenance> glMaintenances,
            Set<Long> glIds,
            String reconDateString,
            boolean isThirdPartyCombined,
            Map<Long, List<TransactionRecord>> destTransactionsByGl,
            Map<Long, BalanceData> balancesByGl,
            ModuleType moduleType
    ) throws FilerException {

        NostroStmtReaderOutput nostroStmtReaderOutput = null;

        if (isThirdPartyCombined) {

            //Todo: Get rid of this if block

            log.info("Fetching combined destination records");

            Optional<Long> glIdWithConfiguredFile = fileConfigRepository.findFirstGlMaintenanceIdBySourceType(
                    glIds, SourceType.DESTINATION
            );
            if (glIdWithConfiguredFile.isEmpty()) {
                throw new IllegalStateException(
                        "Ensure at least one destination file has been configured in this module"
                );
            }

            FileProcessingResult fileProcessingResult = transactionFilePreview.processReconciliationFileWithBalances(
                    SourceType.DESTINATION, glIdWithConfiguredFile.get(), reconDateString, null, moduleType
            );

            //Transactions
            List<TransactionRecord> combinedDestRecords = Optional.of(fileProcessingResult.getTransactions())
                    .orElse(Collections.emptyList());
            mapTransactionsToGl(combinedDestRecords, glMaintenances, destTransactionsByGl, "destination");

            log.info("Done fetching combined destination records");

        } else {

            log.info("Fetching destination records");

            if (!Objects.equals(moduleType.getReconType(), ReconType.NOSTROS)) {

                for (Long glId : glIds) {
                    FileProcessingResult fileProcessingResult = transactionFilePreview.processReconciliationFileWithBalances(
                            SourceType.DESTINATION, glId, reconDateString, null, moduleType
                    );

                    //Transactions
                    List<TransactionRecord> destRecords = Optional.of(fileProcessingResult.getTransactions())
                            .orElse(Collections.emptyList());
                    destTransactionsByGl.put(glId, destRecords);

                    //Balances
                    Balances balances = fileProcessingResult.getBalances();

                    boolean noRecordsPresent = destRecords.isEmpty() && balances != null;
                    boolean openingBalIsEmpty = noRecordsPresent && (
                            balances.getOpeningBalance() == null || balances.getOpeningBalance() == 0
                    );
                    boolean closingBalIsEmpty = noRecordsPresent && (
                            balances.getClosingBalance() == null || balances.getClosingBalance() == 0
                    );

                    if (openingBalIsEmpty && closingBalIsEmpty) {
                        glBalanceRepository.findLastBalanceBySourceType(glId, SourceType.DESTINATION).ifPresent(glBalance -> {
                            if (!Objects.isNull(glBalance.getClosingBalance())) {
                                balances.setOpeningBalance(glBalance.getClosingBalance());
                                balances.setClosingBalance(glBalance.getClosingBalance());
                            }
                        });
                    }

                    balancesByGl.computeIfAbsent(glId, k -> new BalanceData()).setDestBalances(balances);
                }

            } else {
                //Nostro transactions
                nostroStmtReaderOutput = nostroFileReader.processNostroFiles(
                        glMaintenances, glIds, moduleType, reconDateString,
                        "Variance Check", SourceType.DESTINATION
                );
                destTransactionsByGl.putAll(nostroStmtReaderOutput.transactionsByGl());

                //Nostro balances
                Map<Long, Balances> balancesMap = nostroStmtReaderOutput.balancesByGl();
                for (Map.Entry<Long, Balances> entry : balancesMap.entrySet()) {
                    Long glId = entry.getKey();
                    Balances balances = entry.getValue();
                    balancesByGl.computeIfAbsent(glId, k -> new BalanceData()).setDestBalances(balances);
                }

            }

            log.info("Done fetching destination records");
        }

        return Optional.ofNullable(nostroStmtReaderOutput);

    }

    private void mapTransactionsToGl(
            List<TransactionRecord> transactions,
            List<GlMaintenance> glMaintenances,
            Map<Long, List<TransactionRecord>> transactionsByGl,
            String source
    ) {
        log.info("Mapping {} transactions to their respective GLs", transactions.size());

        for (TransactionRecord t : transactions) {
            Long glId = findGlId(t, glMaintenances, source);
            if (glId != null) {
                transactionsByGl.computeIfAbsent(glId, k -> new ArrayList<>()).add(t);
            } else {
                log.warn("Could not map {} transaction with RRN {} to any active GL in this module",
                        source,
                        t.getRrn()
                );
            }
        }
    }

    private Long findGlId(TransactionRecord tx, List<GlMaintenance> glMaintenances, String source) {
        if ((source.equalsIgnoreCase("source") && tx.getGlAccount() != null)
                || (source.equalsIgnoreCase("destination") && tx.getStatementAccount() != null)
        ) {
            boolean isSourceTx = source.equalsIgnoreCase("source");
            String normalizedAccount = isSourceTx ? tx.getGlAccount().trim() : tx.getStatementAccount().trim();
            Optional<Long> glId = glMaintenances.stream()
                    .filter(glMaintenance ->
                            isSourceTx
                                    ? glMaintenance.getGlNumber().equalsIgnoreCase(normalizedAccount)
                                    : glMaintenance.getStatementAccountNumber().equalsIgnoreCase(normalizedAccount)
                    )
                    .map(GlMaintenance::getId)
                    .findFirst();
            if (glId.isPresent()) {
                return glId.get();
            }
        }

        return null;
    }

    private VarianceResult processGlVariance(
            GlMaintenance glMaintenance,
            LocalDate reconDate,
            ModuleType moduleType,
            VarianceCheckConfig checkConfig,
            ReconData reconData,
            Optional<NostroStmtReaderOutput> nostroStmtReaderOutput
    ) {

        log.info("\n");
        log.info("---------- Processing GL: {} ----------", glMaintenance.getGlName());

        TransactionData txData = reconData.getTransactionData();
        BalanceData balanceData = reconData.getBalanceData();

        VarianceCalculation entity = new VarianceCalculation();
        VarianceCalculationDTO dto = new VarianceCalculationDTO();

        initializeCommonFields(entity, dto, glMaintenance, reconDate, nostroStmtReaderOutput);

        //Get current and prev balances
        VarianceCalculationBalances balances = populateBalances(glMaintenance, balanceData);

        // Calculate source variance
        if (moduleType.getHasSourceBalance()) {
            processSourceVariance(
                    entity, dto, txData.getSourceTransactions(),
                    balances, checkConfig.isCheckSourceVariance()
            );
        }

        // Calculate destination variance
        if (moduleType.getHasDestBalance()) {
            processDestinationVariance(
                    entity, dto, txData.getDestTransactions(),
                    balances, checkConfig.isCheckDestVariance()
            );
        }

        // Calculate net variance (if both source and dest balances exist)
        if (moduleType.getHasSourceBalance() && moduleType.getHasDestBalance()) {
            processNetVariance(entity, dto, txData.getCarriedForwardTransactions(), moduleType);
        }

        return new VarianceResult(entity, dto);
    }

    private void processSourceVariance(
            VarianceCalculation entity,
            VarianceCalculationDTO dto,
            List<TransactionRecord> sourceTransactions,
            VarianceCalculationBalances balances,
            boolean checkVariance
    ) {

        BigDecimal sourceClosingBal = balances.getCurrentSourceClosingBal();
        BigDecimal sourceCredits = sumTransactionAmounts(sourceTransactions, "C");
        BigDecimal sourceDebits = sumTransactionAmounts(sourceTransactions, "D");

        log.info("Total source transactions: {}", sourceTransactions.size());
        log.info("Source closing balance: {}", formatAmount(sourceClosingBal));
        log.info("Source credits sum: {}", formatAmount(sourceCredits));
        log.info("Source debits sum: {}", formatAmount(sourceDebits));

        entity.setCurrentSourceClosingBal(sourceClosingBal);
        entity.setCurrentSourceCredits(sourceCredits);
        entity.setCurrentSourceDebits(sourceDebits);

        dto.setCurrentSourceClosingBal(sourceClosingBal);
        dto.setCurrentSourceCredits(sourceCredits);
        dto.setCurrentSourceDebits(sourceDebits);

        // Check file integrity if previous balances exist
        if (checkVariance) {
            log.info("Checking Source File Integrity.....");

            BigDecimal prevClosingBal = balances.getPrevSourceClosingBal();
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
            List<TransactionRecord> destTransactions,
            VarianceCalculationBalances balances,
            boolean checkVariance
    ) {

        BigDecimal destClosingBal = balances.getCurrentDestClosingBal();
        BigDecimal destCredits = sumTransactionAmounts(destTransactions, "C");
        BigDecimal destDebits = sumTransactionAmounts(destTransactions, "D");

        log.info("Total destination transactions: {}", destTransactions.size());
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

            BigDecimal prevClosingBal = balances.getPrevDestClosingBal();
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
            List<Transactions> carriedForwardTxs,
            ModuleType moduleType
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
                entity.getCurrentDestinationClosingBal(),
                moduleType
        );

        entity.setNetComputedVariance(netVariance);
        dto.setNetComputedVariance(netVariance);
    }


    public BigDecimal computeNetVariance(
            BigDecimal sourceCredits,
            BigDecimal sourceDebits,
            BigDecimal destCredits,
            BigDecimal destDebits,
            BigDecimal sourceClosingBal,
            BigDecimal destClosingBal,
            ModuleType moduleType
    ) {

        log.info("Processing Net Variance.....");

        BigDecimal adjustedSourceBal = invertSign(sourceClosingBal, moduleType);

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

        BigDecimal netVariance = adjustedDestClosingBal
                .subtract(adjustedSourceClosingBal)
                .setScale(2, RoundingMode.HALF_UP);

        log.info("Net variance (adjusted destination balance - adjusted source balance): {}", formatAmount(netVariance));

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

        if (!moduleType.getHasVarianceCheck()) {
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

    private VarianceCheckConfig determineVarianceChecks(ModuleType moduleType, Long glId) {
        // TODO: Consider onboarded closing balances in case no completed recon is found

        boolean checkSource = moduleType.getHasSourceBalance()
                && glBalanceRepository
                .findLastBalanceBySourceType(glId, SourceType.SOURCE)
                .isPresent();

        boolean checkDest = moduleType.getHasDestBalance()
                && glBalanceRepository
                .findLastBalanceBySourceType(glId, SourceType.DESTINATION)
                .isPresent();


        return new VarianceCheckConfig(
                checkSource,
                checkDest
        );
    }

    private void initializeCommonFields(
            VarianceCalculation entity,
            VarianceCalculationDTO dto,
            GlMaintenance glMaintenance,
            LocalDate reconDate,
            Optional<NostroStmtReaderOutput> nostroStmtReaderOutput
    ) {

        entity.setReconDate(reconDate);
        entity.setGlMaintenance(glMaintenance);
        if (glMaintenance.getCurrencies() != null && !glMaintenance.getCurrencies().isEmpty()) {
            entity.setCurrency(glMaintenance.getCurrencies().get(0));
        }

        dto.setReconDate(reconDate);
        dto.setGlName(glMaintenance.getGlName());
        dto.setGlNumber(glMaintenance.getGlNumber());
        dto.setStatementAccountNumber(glMaintenance.getStatementAccountNumber());
        dto.setCurrency(glMaintenance.getCurrencies() != null && !glMaintenance.getCurrencies().isEmpty()
                ? glMaintenance.getCurrencies().get(0).getCurrencyName()
                : "");

        if (nostroStmtReaderOutput.isPresent()) {
            NostroStmtReaderOutput output = nostroStmtReaderOutput.get();

            if (output.accountsWithoutFiles().contains(glMaintenance.getStatementAccountNumber())) {
                entity.setHasMTs(false);
                dto.setHasMTs(false);
            } else {
                entity.setHasMTs(true);
                dto.setHasMTs(true);
            }
        }
    }

    private VarianceCalculationBalances populateBalances(
            GlMaintenance glMaintenance,
            BalanceData balanceData
    ) {

        BigDecimal currentSourceClosingBal = BigDecimal.ZERO;
        BigDecimal currentDestClosingBal = BigDecimal.ZERO;
        BigDecimal prevSourceClosingBal = BigDecimal.ZERO;
        BigDecimal prevDestClosingBal = BigDecimal.ZERO;

        //Current closing balances
        Balances sourceBalances = balanceData.getSourceBalances();
        Balances destBalances = balanceData.getDestBalances();

        if (!Objects.isNull(sourceBalances)
                && !Objects.isNull(sourceBalances.getClosingBalance())
        ) {
            currentSourceClosingBal = BigDecimal.valueOf(sourceBalances.getClosingBalance());
        }

        if (!Objects.isNull(destBalances)
                && !Objects.isNull(destBalances.getClosingBalance())
        ) {
            currentDestClosingBal = BigDecimal.valueOf(destBalances.getClosingBalance());
        }

        //Prev closing balances
        Optional<GLBalance> prevSourceBalances = glBalanceRepository.findLastBalanceBySourceType(
                glMaintenance.getId(), SourceType.SOURCE
        );

        Optional<GLBalance> prevDestBalances = glBalanceRepository.findLastBalanceBySourceType(
                glMaintenance.getId(), SourceType.DESTINATION
        );

        if (prevSourceBalances.isPresent()
                && !Objects.isNull(prevSourceBalances.get().getClosingBalance())
        ) {
            prevSourceClosingBal = BigDecimal.valueOf(prevSourceBalances.get().getClosingBalance());
        }

        if (prevDestBalances.isPresent()
                && !Objects.isNull(prevDestBalances.get().getClosingBalance())
        ) {
            prevDestClosingBal = BigDecimal.valueOf(prevDestBalances.get().getClosingBalance());
        }


        return new VarianceCalculationBalances(
                currentSourceClosingBal,
                currentDestClosingBal,
                prevSourceClosingBal,
                prevDestClosingBal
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

    private BigDecimal invertSign(BigDecimal balance, ModuleType moduleType) {
        if (ReconType.NOSTROS.equals(moduleType.getReconType())) {
            int comparison = balance.compareTo(BigDecimal.ZERO);
            if (comparison < 0) {
                return balance.abs();
            } else if (comparison > 0) {
                return balance.negate();
            }
        }

        return balance;

    }

    private BigDecimal sumTransactionAmounts(List<TransactionRecord> transactions, String tranType) {
        return transactions.stream()
                .filter(tx -> tranType.equalsIgnoreCase(tx.getTranType()))
                .map(TransactionRecord::getTranAmount)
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
            Set<Long> glIds,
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

    @Getter
    private static class VarianceCheckConfig {
        private final boolean checkSourceVariance;
        private final boolean checkDestVariance;

        public VarianceCheckConfig(boolean checkSource, boolean checkDest) {
            this.checkSourceVariance = checkSource;
            this.checkDestVariance = checkDest;
        }
    }

    private record VarianceResult(VarianceCalculation entity, VarianceCalculationDTO dto) {
    }
}
