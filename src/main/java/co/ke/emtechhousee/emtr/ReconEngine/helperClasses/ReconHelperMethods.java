package co.ke.emtechhousee.emtr.ReconEngine.helperClasses;

import co.ke.emtechhousee.emtr.ChargeIdentifier.Models.ChargeIdentifier;
import co.ke.emtechhousee.emtr.ChargeIdentifier.Repositories.ChargeIdentifierRepository;
import co.ke.emtechhousee.emtr.ChargeIdentifier.Services.ChargeIdentifierService;
import co.ke.emtechhousee.emtr.ReconEngine.branchhandler.BalancerExtractor;
import co.ke.emtechhousee.emtr.ReconEngine.branchhandler.models.ReconBranches;
import co.ke.emtechhousee.emtr.ReconEngine.enums.AmountOperation;
import co.ke.emtechhousee.emtr.ReconEngine.enums.PreConditionAction;
import co.ke.emtechhousee.emtr.ReconEngine.models.CreditAmortizationTracker;
import co.ke.emtechhousee.emtr.ReconEngine.models.NewOutstandingTracker;
import co.ke.emtechhousee.emtr.ReconEngine.models.PreprocessingConfigurations;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.CreditAmortizationTrackerRepository;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.PreprocessingConfigurationsRepository;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.TransactionsRepository;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.ReconEngine.services.recon.ReconProgressTracker;
import co.ke.emtechhousee.emtr.ReconEngine.utils.pesalinkutils.DataProcessor;
import co.ke.emtechhousee.emtr.StandardConfigs.CurrencyConfigs.Models.Currency;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.repository.FileConfigRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleSession;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleSessionRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.enums.ReconType;
import co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.Repository.ReconStatusRepo;
import co.ke.emtechhousee.emtr.Utils.Consants.CONSTANTS;
import co.ke.emtechhousee.emtr.Utils.EntityResponse;
import co.ke.emtechhousee.emtr.Utils.GLBalances.Model.GLBalance;
import co.ke.emtechhousee.emtr.Utils.GLBalances.Repo.GLBalanceRepository;
import co.ke.emtechhousee.emtr.Utils.GLBalances.Service.GlBalanceService;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.NostroFileReader.repo.NostroFileColumnConfigRepo;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.NostroFileReader.service.NostroFileReader;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.Balances;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.FileProcessingResult;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.TransactionRecord;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.nostro.NostroStmtReaderOutput;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions.FileNotFoundException;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions.ProductConfigNotFoundException;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.components.TransactionFilePreview;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig.ColumnConfig;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig.DynamicTransactionRecordBuilder;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig.ReconTypeConfigProcessor;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig.ReconTypeFileInfo;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.GFRProductConfigRequest;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Models.ReconMgt;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Repository.ReconMgtRepo;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Enum.ReconMgtStatus;
import co.ke.emtechhousee.emtr.VarianceCheck.DTO.ReconData;
import co.ke.emtechhousee.emtr.VarianceCheck.Repository.VarianceCalculationRepo;
import co.ke.emtechhousee.emtr.VarianceCheck.Service.TransactionsCacheService;
import co.ke.emtechhousee.emtr.exceptions.custom.InvalidDateFormatException;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceValidationException;
import co.ke.emtechhousee.emtr.exceptions.dto.FileMissChoiceException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import com.github.sisyphsu.dateparser.DateParserUtils;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component
@Slf4j
@RequiredArgsConstructor
public class ReconHelperMethods {

    private final SimpleDateFormat DATE_FORMAT = new SimpleDateFormat("yyyy-MM-dd");
    private final ReconStatusRepo reconStatusRepo;
    private final TransactionFilePreview transactionFilePreview;
    private final TransactionsRepository transactionsRepository;
    private final ChargeIdentifierRepository chargeIdentifierRepo;
    private final ChargeIdentifierService chargeIdentificationService;
    private final ReconMgtRepo reconMgtRepo;
    private final FileConfigRepository fileConfigRepository;
    private final ModuleTypeRepo moduleTypeRepo;
    private final GlBalanceService glBalanceService;
    private final TransactionsCacheService transactionsCacheService;
    private final PreprocessingConfigurationsRepository preprocessingConfigurationsRepository;
    private final DataProcessor processor;
    private final ModuleSessionRepository sessionRepository;
    private final VarianceCalculationRepo varianceCalculationRepo;
    private final GLBalanceRepository gLBalanceRepository;
    private final NostroFileColumnConfigRepo nostroFileColumnConfigRepo;
    private final BalancerExtractor balanceExtractor;
    private final ReconTypeConfigProcessor reconTypeConfigProcessor;
    private final DynamicTransactionRecordBuilder dynamicTransactionRecordBuilder;
    private final CreditAmortizationTrackerRepository creditAmortizationTrackerRepository;


    private void applyToColumn(Transactions txn, String col, AmountOperation op, BigDecimal value) {
        switch (col) {
            case "tranamount" -> txn.setTranAmount(op.apply(txn.getTranAmount(), value));
            case "feeamount" -> txn.setFeeAmount(op.apply(txn.getFeeAmount(), value));
            case "commissionamount" -> txn.setCommissionAmount(op.apply(txn.getCommissionAmount(), value));
            case "fxamount" -> txn.setFxAmount(op.apply(txn.getFxAmount(), value));
            case "totalamount" -> txn.setTotalAmount(op.apply(txn.getTotalAmount(), value));
            case "columna" -> txn.setColumnA(op.apply(txn.getColumnA(), value));
            case "columnb" -> txn.setColumnB(op.apply(txn.getColumnB(), value));
            case "columnc" -> txn.setColumnC(op.apply(txn.getColumnC(), value));
            case "columnd" -> txn.setColumnD(op.apply(txn.getColumnD(), value));
            case "columne" -> txn.setColumnE(op.apply(txn.getColumnE(), value));
        }
    }

    private final NostroFileReader nostroFileReader;
    private final ReconProgressTracker reconProgressTracker;


    public static long buildLockKey(Long moduleTypeId) {
        return Objects.hash(moduleTypeId);
    }

    public Validator validator(Transactions transaction1, Transactions transaction2,
                               GlMaintenance gl1, GlMaintenance gl2) {
        List<String> errors = new ArrayList<>();

        if (!Objects.equals(gl1.getId(), gl2.getId())) {
            errors.add(String.format("Matched but completed in wrong GL. Core GL: %s (%s), ThirdParty mapped to GL: %s (%s)",
                    gl1.getGlName(), gl1.getGlNumber(), gl2.getGlName(), gl2.getGlNumber()));
        }

        String gl1Number = safeString(transaction1.getGlAccount()).toUpperCase().trim();
        String tpSmtmtAcc = safeString(transaction2.getStatementAccount()).toUpperCase().trim();

        if (!gl1Number.isEmpty() && !gl1Number.equals(safeString(gl1.getGlNumber()).trim().toUpperCase())) {
            errors.add("Core glAccount does not match expected GL number");
        }
        if (!tpSmtmtAcc.isEmpty() && !tpSmtmtAcc.equals(safeString(gl1.getStatementAccountNumber()).trim().toUpperCase())) {
            errors.add("Third-party statementAccount does not match expected");
        }
        boolean valid = errors.isEmpty();
        return new Validator(valid, valid ? null : String.join("; ", errors));
    }

    public boolean isAmountColumn(String columnName) {
        if (columnName == null) return false;

        String lowerColumn = columnName.toLowerCase();
        return lowerColumn.contains("amount") ||
                lowerColumn.startsWith("columna") ||
                lowerColumn.startsWith("columnb") ||
                lowerColumn.startsWith("columnc") ||
                lowerColumn.startsWith("columnd") ||
                lowerColumn.startsWith("columne");
    }

    public Date parseReconDate(String dateStr) throws InvalidDateFormatException, ParseException {
        DATE_FORMAT.setLenient(false);
        Date date = DATE_FORMAT.parse(dateStr);
        if (!DATE_FORMAT.format(date).equals(dateStr)) throw new InvalidDateFormatException();
        return date;
    }

    public String formatReconDate(Date date) {
        if (date == null) {
            return null;
        }
        DATE_FORMAT.setLenient(false);
        return DATE_FORMAT.format(date);
    }

    public LocalDate parseLocalDate(String dateStr) {
        try {
            return LocalDate.parse(dateStr);
        } catch (Exception e) {
            log.error("Error encountered when trying to parse {} into LocalDate object. Expected format was yyyy-MM-dd. Error: {}",
                    dateStr, e.getMessage(), e
            );
            return null;
        }
    }


    public String safeString(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    public BigDecimal safeBigDecimal(Object o) {
        switch (o) {
            case null -> {
                return BigDecimal.ZERO;
            }
            case BigDecimal bd -> {
                return bd;
            }
            case Number n -> {
                return new BigDecimal(n.toString());
            }
            case String s -> {
                try {
                    return new BigDecimal(s.replace(",", "").trim());
                } catch (Exception ignored) {
                }
            }
            default -> {
            }
        }
        return BigDecimal.ZERO;
    }


    /** Scales a completed/total ratio into a [bandStart, bandEnd] percentage band and reports it
     * under the "Loading files" stage — used to give per-GL feedback instead of a single silent
     * jump across the whole file-loading phase. */
    private void reportGlLoadProgress(Long moduleTypeId, int completedGls, int totalGls, int bandStart, int bandEnd) {
        if (totalGls <= 0) return;
        int percentage = bandStart + (int) Math.round((completedGls / (double) totalGls) * (bandEnd - bandStart));
        reconProgressTracker.update(moduleTypeId, "Loading files", Math.min(percentage, bandEnd));
    }

    public void getRecords(List<GlMaintenance> validatedGls, String reconDateStr, Date processingDate, List<Transactions> allCoreRecords, List<Transactions> allThirdPartyRecords, List<Transactions> bridgeRecords, boolean isCoreCombined, boolean isThirdPartyCombined, Boolean hasBridgeFile, ModuleType moduleType, ModuleSession session, boolean proceedOnFileMiss, List<GLBalance> allGlBalances) throws Exception {

       if (ReconType.DEAL_MATCHING.equals(moduleType.getReconType())) {
            log.info("DEAL_MATCHING detected. Routing directly to NostroFileReader.");

            // Determine expected message type from module name (FX → 300, MM → 320)
            String moduleName = moduleType.getModuleName().toUpperCase();
            String expectedMsgType;
            if (moduleName.contains("FX")) {
                expectedMsgType = "300";
            } else if (moduleName.contains("MM")) {
                expectedMsgType = "320";
            } else {
                // Fallback – process both (should not happen if modules are correctly named)
                log.warn("Module '{}' does not contain 'FX' or 'MM' – will process all message types.", moduleType.getModuleName());
                expectedMsgType = null; // means all
            }

            Map<Long, GlMaintenance> glMap = validatedGls.stream()
                    .collect(Collectors.toMap(GlMaintenance::getId, gl -> gl));
            Set<Long> glIds = glMap.keySet();

            // 1st call: SOURCE
            NostroStmtReaderOutput sourceOutput = nostroFileReader.processNostroFiles(
                    validatedGls, glIds, moduleType, reconDateStr, "Recon", SourceType.SOURCE
            );

            // 2nd call: DESTINATION
            NostroStmtReaderOutput destOutput = nostroFileReader.processNostroFiles(
                    validatedGls, glIds, moduleType, reconDateStr, "Recon", SourceType.DESTINATION
            );

            // Fetch preprocessing configs for both sides
            List<PreprocessingConfigurations> coreConfigs = preprocessingConfigurationsRepository
                    .findByModuleType_IdAndSourceTypeAndActiveTrue(moduleType.getId(), SourceType.SOURCE);
            List<PreprocessingConfigurations> tpConfigs = preprocessingConfigurationsRepository
                    .findByModuleType_IdAndSourceTypeAndActiveTrue(moduleType.getId(), SourceType.DESTINATION);

            for (Long glId : glIds) {
                GlMaintenance gl = glMap.get(glId);

                // SOURCE → allCoreRecords
                List<TransactionRecord> srcRecords = sourceOutput.transactionsByGl().getOrDefault(glId, Collections.emptyList());
                List<Transactions> coreRecords = transactionsMapper(
                        srcRecords, processingDate, SourceType.SOURCE, moduleType, gl, coreConfigs, session
                );

                // Filter by message type if expectedMsgType is set
                if (expectedMsgType != null) {
                    coreRecords = coreRecords.stream()
                            .filter(t -> expectedMsgType.equals(t.getColumnG()))
                            .collect(Collectors.toList());
                    log.debug("Filtered SOURCE records for GL {} to {} transactions of type {}", 
                            gl.getGlName(), coreRecords.size(), expectedMsgType);
                }
                allCoreRecords.addAll(coreRecords);

                // DESTINATION → allThirdPartyRecords
                List<TransactionRecord> destRecords = destOutput.transactionsByGl().getOrDefault(glId, Collections.emptyList());
                List<Transactions> tpRecords = transactionsMapper(
                        destRecords, processingDate, SourceType.DESTINATION, moduleType, gl, tpConfigs, session
                );

                if (expectedMsgType != null) {
                    tpRecords = tpRecords.stream()
                            .filter(t -> expectedMsgType.equals(t.getColumnG()))
                            .collect(Collectors.toList());
                    log.debug("Filtered DESTINATION records for GL {} to {} transactions of type {}", 
                            gl.getGlName(), tpRecords.size(), expectedMsgType);
                }
                allThirdPartyRecords.addAll(tpRecords);

                // (Optional) Balances – not used for DEAL_MATCHING, but can be skipped.
            }

            log.info("DEAL_MATCHING completed: Core={}, ThirdParty={}", 
                    allCoreRecords.size(), allThirdPartyRecords.size());
            return; // skip the rest of getRecords
        }

        Long moduleTypeId = moduleType.getId();
        Long sessionId = session != null ? session.getId() : null;

        List<PreprocessingConfigurations> coreConfigs = preprocessingConfigurationsRepository.findByModuleType_IdAndSourceTypeAndActiveTrue(moduleTypeId, SourceType.SOURCE);
        List<PreprocessingConfigurations> tpConfigs = preprocessingConfigurationsRepository.findByModuleType_IdAndSourceTypeAndActiveTrue(moduleTypeId, SourceType.DESTINATION);
        List<PreprocessingConfigurations> bridgeConfigs = preprocessingConfigurationsRepository.findByModuleType_IdAndSourceTypeAndActiveTrue(moduleTypeId, SourceType.BRIDGE);

        boolean isControlledGl = preprocessingConfigurationsRepository.existsByModuleType_IdAndActiveTrueAndIsControlledGlTrue(moduleTypeId);

        log.info("===============GET RECORDS==========");
        Map<Long, ReconData> cachedReconData = transactionsCacheService.getReconData(moduleTypeId);
        boolean cacheAvailable = !cachedReconData.isEmpty();

        preflightRequiredReconFiles(validatedGls, reconDateStr, sessionId, moduleType, isCoreCombined, isThirdPartyCombined, Boolean.TRUE.equals(hasBridgeFile), isControlledGl, proceedOnFileMiss, cachedReconData);
        Map<FileReadKey, CompletableFuture<FileProcessingResult>> preloadedFiles = preloadRequiredReconFiles(validatedGls, reconDateStr, sessionId, moduleType, isCoreCombined, isThirdPartyCombined, Boolean.TRUE.equals(hasBridgeFile), isControlledGl, proceedOnFileMiss, cachedReconData);

        if (cacheAvailable) {

            for (ReconData rd : cachedReconData.values()) {
                if (rd.getTransactionData() == null) continue;
                for (Transactions t : rd.getTransactionData().getCarriedForwardTransactions()) {
                    t.setCarriedForward(true);
                    if (SourceType.SOURCE.equals(t.getSource())) allCoreRecords.add(t);
                    else if (SourceType.DESTINATION.equals(t.getSource())) allThirdPartyRecords.add(t);
                }
                rd.getTransactionData().getCarriedForwardTransactions().clear();
            }

        } else {
            List<Transactions> allOutstanding = getOutstandingTransactions(moduleTypeId, processingDate, session);
            if (!allOutstanding.isEmpty()) {
                for (Transactions t : allOutstanding) {
                    t.setCarriedForward(true);
                    if (SourceType.SOURCE.equals(t.getSource())) allCoreRecords.add(t);
                    else if (SourceType.DESTINATION.equals(t.getSource())) allThirdPartyRecords.add(t);
                }
                log.info("Outstanding loaded from DB — core={}, tp={}", allCoreRecords.size(), allThirdPartyRecords.size());
            } else {
                log.info("No outstanding transactions found for module={}", moduleTypeId);
            }
        }

        Map<String, GlMaintenance> glNumberLookupMap = new HashMap<>();
        Map<String, GlMaintenance> statementAccountLookupMap = new HashMap<>();
        if (isCoreCombined) {
            for (GlMaintenance gl : validatedGls) {
                if (gl.getGlNumber() == null || gl.getGlNumber().isBlank()) {
                    throw new ResourceValidationException(
                            "Unable to route transactions — GL '" + gl.getGlName() + "' has no glNumber configured, required for core-combined routing.");
                }
                glNumberLookupMap.put(gl.getGlNumber().trim().toUpperCase(), gl);
            }
        }
        if (isThirdPartyCombined) {
            for (GlMaintenance gl : validatedGls) {
                if (gl.getStatementAccountNumber() == null || gl.getStatementAccountNumber().isBlank()) {
                    throw new ResourceValidationException(
                            "Unable to route transactions — GL '" + gl.getGlName() + "' has no statementAccountNumber configured, required for third-party-combined routing.");
                }
                statementAccountLookupMap.put(gl.getStatementAccountNumber().trim().toUpperCase(), gl);
            }
        }

        if (isCoreCombined) {
            GlMaintenance refGl = findGl(validatedGls, SourceType.SOURCE);
            Long firstGlId = refGl.getId();
            ReconData cachedFirst = cachedReconData.get(firstGlId);
            if (cachedFirst != null && cachedFirst.getTransactionData() != null) {
                List<Transactions> cachedCoreTxns = transactionsMapper(cachedFirst.getTransactionData().getSourceTransactions(), processingDate, SourceType.SOURCE, moduleType, null, coreConfigs, session);
                mapCoreTransactionsToGl(cachedCoreTxns, glNumberLookupMap, allCoreRecords);
                if (cachedFirst.getTransactionData() != null && cachedFirst.getTransactionData().getSourceTransactions() != null) {
                    cachedFirst.getTransactionData().getSourceTransactions().clear();
                }
                if (ReconType.BRANCH.equals(moduleType.getReconType())) {
                    List<GLBalance> branchBalances = balanceExtractor.extractBalancesPerBranch(moduleType, cachedCoreTxns, SourceType.SOURCE);
                    allGlBalances.addAll(branchBalances);
                    allGlBalances.addAll(resolveMissingBranchBalances(branchBalances, validatedGls.getFirst(), SourceType.SOURCE, processingDate, moduleType, session));
                } else if (cachedFirst.getBalanceData() != null && cachedFirst.getBalanceData().getSourceBalances() != null) {
                    allGlBalances.addAll(balancesMapper(cachedFirst.getBalanceData().getSourceBalances(), processingDate, SourceType.SOURCE, moduleType, refGl, session, glNumberLookupMap, statementAccountLookupMap));
                    cachedFirst.getBalanceData().setSourceBalances(null);
                }

            } else {
                FileProcessingResult fp = getPreloadedFile(preloadedFiles, SourceType.SOURCE, firstGlId, reconDateStr, sessionId, moduleType, validatedGls.getFirst(), proceedOnFileMiss);
                List<Transactions> combinedCoreRecords = transactionsMapper(Optional.of(fp.getTransactions()).orElse(Collections.emptyList()), processingDate, SourceType.SOURCE, moduleType, null, coreConfigs, session);
                if (ReconType.BRANCH.equals(moduleType.getReconType())) {
                    List<GLBalance> branchBalances = balanceExtractor.extractBalancesPerBranch(moduleType, combinedCoreRecords, SourceType.SOURCE);
                    allGlBalances.addAll(branchBalances);
                    allGlBalances.addAll(resolveMissingBranchBalances(branchBalances, validatedGls.getFirst(), SourceType.SOURCE, processingDate, moduleType, session));
                } else {
                    allGlBalances.addAll(balancesMapperFromResult(fp, processingDate, SourceType.SOURCE, moduleType, refGl, session, glNumberLookupMap, statementAccountLookupMap));
                }
                if (proceedOnFileMiss) {
                    allGlBalances.addAll(resolveMissingFileBalances(validatedGls.getFirst(), SourceType.SOURCE, processingDate, moduleType, session, allGlBalances, reconDateStr));
                }
                mapCoreTransactionsToGl(combinedCoreRecords, glNumberLookupMap, allCoreRecords);

                if (fp.getTransactions() != null) {
                    fp.getTransactions().clear();
                }
                fp.setBalances(null);
                if (fp.getBalancesList() != null) {
                    fp.getBalancesList().clear();
                }

                List<ChargeIdentifier> allCoreChargeIdentifiers = validatedGls.stream().flatMap(gl -> chargeIdentifierRepo.findByGlMaintenance_IdAndSourceType(gl.getId(), SourceType.SOURCE).stream()).toList();
                if (!allCoreChargeIdentifiers.isEmpty()) {
                    chargeIdentificationService.identifyCharges(combinedCoreRecords, allCoreChargeIdentifiers);
                }
            }

        } else {
            int coreGlIndex = 0;
            for (GlMaintenance gl : validatedGls) {
                ReconData cachedGl = cachedReconData.get(gl.getId());
                if (cachedGl != null && cachedGl.getTransactionData() != null) {
                    List<Transactions> cachedCoreTxns = transactionsMapper(cachedGl.getTransactionData().getSourceTransactions(), processingDate, SourceType.SOURCE, moduleType, gl, coreConfigs, session);
                    if (ReconType.BRANCH.equals(moduleType.getReconType())) {
                        List<GLBalance> branchBalances = balanceExtractor.extractBalancesPerBranch(moduleType, cachedCoreTxns, SourceType.SOURCE);
                        allGlBalances.addAll(branchBalances);
                        allGlBalances.addAll(resolveMissingBranchBalances(branchBalances, gl, SourceType.SOURCE, processingDate, moduleType, session));
                    }
                    allCoreRecords.addAll(cachedCoreTxns);
                    if (cachedGl.getTransactionData() != null && cachedGl.getTransactionData().getSourceTransactions() != null) {
                        cachedGl.getTransactionData().getSourceTransactions().clear();
                    }
                    if (!ReconType.BRANCH.equals(moduleType.getReconType()) && cachedGl.getBalanceData() != null && cachedGl.getBalanceData().getSourceBalances() != null) {
                        allGlBalances.addAll(balancesMapper(cachedGl.getBalanceData().getSourceBalances(),
                                processingDate, SourceType.SOURCE, moduleType, gl, session));
                        cachedGl.getBalanceData().setSourceBalances(null);
                    }

                } else {
                    if (Objects.equals(moduleType.getReconType(), ReconType.NOSTROS) && (Objects.isNull(gl.getGlNumber()) || gl.getGlNumber().isBlank())) {
                        NostroStmtReaderOutput output = nostroFileReader.processNostroFiles(validatedGls, Set.of(gl.getId()), moduleType, reconDateStr, "Recon", SourceType.SOURCE);
                        List<TransactionRecord> transactionRecords = output.transactionsByGl().get(gl.getId());
                        Balances balances = output.balancesByGl().get(gl.getId());

                        List<Transactions> coreRecords = transactionsMapper(Optional.ofNullable(transactionRecords).orElse(Collections.emptyList()), processingDate, SourceType.SOURCE, moduleType, gl, coreConfigs, session);
                        allCoreRecords.addAll(coreRecords);
                        allGlBalances.addAll(balancesMapper(balances, processingDate, SourceType.SOURCE, moduleType, gl, session));
                    } else {
                        FileProcessingResult fp = getPreloadedFile(preloadedFiles, SourceType.SOURCE, gl.getId(), reconDateStr, sessionId, moduleType, gl, proceedOnFileMiss);
                        List<Transactions> coreRecords = transactionsMapper(Optional.of(fp.getTransactions()).orElse(Collections.emptyList()), processingDate, SourceType.SOURCE, moduleType, gl, coreConfigs, session);
                        if (ReconType.BRANCH.equals(moduleType.getReconType())) {
                            List<GLBalance> branchBalances = balanceExtractor.extractBalancesPerBranch(moduleType, coreRecords, SourceType.SOURCE);
                            allGlBalances.addAll(branchBalances);
                            allGlBalances.addAll(resolveMissingBranchBalances(branchBalances, gl, SourceType.SOURCE, processingDate, moduleType, session));
                        }
                        if (Objects.equals(moduleType.getReconType(), ReconType.PESALINK)) {
                            Set<String> carriedForwardTranIds = allCoreRecords.stream()
                                    .filter(Transactions::isCarriedForward)
                                    .filter(t -> gl.equals(t.getGlMaintenance()) || t.getGlMaintenance() == null)
                                    .map(Transactions::getTranId)
                                    .filter(Objects::nonNull)
                                    .collect(Collectors.toSet());
                            coreRecords = processor.processPesalinkTransactions(coreRecords, moduleType, session, processingDate, validatedGls, carriedForwardTranIds);
                        }
                        if (!ReconType.BRANCH.equals(moduleType.getReconType())) {
                            allGlBalances.addAll(balancesMapperFromResult(fp, processingDate, SourceType.SOURCE, moduleType, gl, session));
                        }
                        if (proceedOnFileMiss) {
                            allGlBalances.addAll(resolveMissingFileBalances(gl, SourceType.SOURCE, processingDate, moduleType, session, allGlBalances, reconDateStr));
                        }

                        List<ChargeIdentifier> chargeIdentifiers = chargeIdentifierRepo
                                .findByGlMaintenance_IdAndSourceType(gl.getId(), SourceType.SOURCE);
                        if (!chargeIdentifiers.isEmpty()) {
                            chargeIdentificationService.identifyCharges(coreRecords, chargeIdentifiers);
                        }
                        allCoreRecords.addAll(coreRecords);
                        if (fp.getTransactions() != null) {
                            fp.getTransactions().clear();
                        }
                        fp.setBalances(null);
                        if (fp.getBalancesList() != null) {
                            fp.getBalancesList().clear();
                        }
                    }
                }
                coreGlIndex++;
                reportGlLoadProgress(moduleTypeId, coreGlIndex, validatedGls.size(), 15, 30);
            }
        }

        if (Objects.equals(moduleType.getReconType(), ReconType.NOSTROS)) {

            
            Map<Long, GlMaintenance> glMap = validatedGls.stream().collect(Collectors.toMap(GlMaintenance::getId, g -> g));
            Set<Long> glIds = glMap.keySet();
            List<Transactions> tempTxns = new ArrayList<>();
            List<GLBalance> tempBalances = new ArrayList<>();

            boolean allFromCache = true;

            for (Long glId : glIds) {
                ReconData cached = cachedReconData.get(glId);

                if (cached != null && cached.getTransactionData() != null) {
                    GlMaintenance gl = glMap.get(glId);
                    List<Transactions> txns = transactionsMapper(cached.getTransactionData().getDestTransactions(), processingDate, SourceType.DESTINATION, moduleType, gl, tpConfigs, session);
                    tempTxns.addAll(txns);
                    if (cached.getTransactionData().getDestTransactions() != null) {
                        cached.getTransactionData().getDestTransactions().clear();
                    }

                    if (cached.getBalanceData() != null && cached.getBalanceData().getDestBalances() != null) {
                        tempBalances.addAll(balancesMapper(cached.getBalanceData().getDestBalances(), processingDate, SourceType.DESTINATION, moduleType, gl, session));
                        cached.getBalanceData().setDestBalances(null);
                    }

                } else {
                    allFromCache = false;
                    break;
                }
            }

            if (allFromCache) {
                allThirdPartyRecords.addAll(tempTxns);
                allGlBalances.addAll(tempBalances);

            } else {
                NostroStmtReaderOutput output = nostroFileReader.processNostroFiles(validatedGls, glIds, moduleType, reconDateStr, "Recon", SourceType.DESTINATION);
                Map<Long, List<TransactionRecord>> txByGl = output.transactionsByGl();
                Map<Long, Balances> balByGl = output.balancesByGl();
                for (Long glId : glIds) {
                    GlMaintenance gl = glMap.get(glId);

                    List<Transactions> txns = transactionsMapper(Optional.ofNullable(txByGl.get(glId)).orElse(Collections.emptyList()), processingDate, SourceType.DESTINATION, moduleType, gl, tpConfigs, session);
                    allThirdPartyRecords.addAll(txns);
                    allGlBalances.addAll(balancesMapper(balByGl.get(glId), processingDate, SourceType.DESTINATION, moduleType, gl, session));
                }
            }

            //Perform Nostro column mapping if not done yet
            if (nostroFileColumnConfigRepo.count() == 0) {
                nostroFileReader.configureNostroFileColumns();
            }

        }else if (isThirdPartyCombined && !isControlledGl) {

            GlMaintenance ref = findGl(validatedGls, SourceType.DESTINATION);
            Long firstGlId = ref.getId();
            ReconData cached = cachedReconData.get(firstGlId);

            if (cached != null && cached.getTransactionData() != null) {
                List<Transactions> txns = transactionsMapper(cached.getTransactionData().getDestTransactions(), processingDate, SourceType.DESTINATION, moduleType, null, tpConfigs, session);
                mapThirdPartyTransactionsToGl(txns, statementAccountLookupMap, allThirdPartyRecords);
                if (cached.getTransactionData().getDestTransactions() != null) {
                    cached.getTransactionData().getDestTransactions().clear();
                }

                if (cached.getBalanceData() != null && cached.getBalanceData().getDestBalances() != null) {
                    allGlBalances.addAll(balancesMapper(cached.getBalanceData().getDestBalances(), processingDate, SourceType.DESTINATION, moduleType, ref, session, glNumberLookupMap, statementAccountLookupMap));
                    cached.getBalanceData().setDestBalances(null);
                }

            } else {
                    FileProcessingResult fp = getPreloadedFile(preloadedFiles, SourceType.DESTINATION, firstGlId, reconDateStr, sessionId, moduleType, validatedGls.getFirst(), proceedOnFileMiss);
                    List<Transactions> txns = transactionsMapper(Optional.ofNullable(fp.getTransactions()).orElse(Collections.emptyList()), processingDate, SourceType.DESTINATION, moduleType, null, tpConfigs, session);
                    if (ReconType.BRANCH.equals(moduleType.getReconType())) {
                        List<GLBalance> branchBalances = balanceExtractor.extractBalancesPerBranch(moduleType, txns, SourceType.DESTINATION);
                        allGlBalances.addAll(branchBalances);
                        allGlBalances.addAll(resolveMissingBranchBalances(branchBalances, validatedGls.getFirst(), SourceType.DESTINATION, processingDate, moduleType, session));
                    } else {
                        allGlBalances.addAll(balancesMapperFromResult(fp, processingDate, SourceType.DESTINATION, moduleType, ref, session, glNumberLookupMap, statementAccountLookupMap));
                    }

                    if (proceedOnFileMiss) {
                        allGlBalances.addAll(resolveMissingFileBalances(validatedGls.getFirst(), SourceType.DESTINATION, processingDate, moduleType, session, allGlBalances, reconDateStr));
                    }

                    mapThirdPartyTransactionsToGl(txns, statementAccountLookupMap, allThirdPartyRecords);

                    List<ChargeIdentifier> allCharges = validatedGls.stream()
                            .flatMap(gl -> chargeIdentifierRepo.findByGlMaintenance_IdAndSourceType(gl.getId(), SourceType.DESTINATION).stream())
                            .toList();

                    if (!allCharges.isEmpty()) {
                        chargeIdentificationService.identifyCharges(txns, allCharges);
                    }

                    if (fp.getTransactions() != null) {
                        fp.getTransactions().clear();
                    }
                    fp.setBalances(null);
                    if (fp.getBalancesList() != null) {
                        fp.getBalancesList().clear();
                    }
            }

        } else {
            if (!isControlledGl) {
                int tpGlIndex = 0;
                for (GlMaintenance gl : validatedGls) {
                    ReconData cached = cachedReconData.get(gl.getId());
                    if (cached != null && cached.getTransactionData() != null) {

                        List<Transactions> txns = transactionsMapper(cached.getTransactionData().getDestTransactions(), processingDate, SourceType.DESTINATION, moduleType, gl, tpConfigs, session);
                        allThirdPartyRecords.addAll(txns);
                        if (cached.getTransactionData().getDestTransactions() != null) {
                            cached.getTransactionData().getDestTransactions().clear();
                        }

                        if (cached.getBalanceData() != null && cached.getBalanceData().getDestBalances() != null) {
                            allGlBalances.addAll(balancesMapper(cached.getBalanceData().getDestBalances(), processingDate, SourceType.DESTINATION, moduleType, gl, session));
                            cached.getBalanceData().setDestBalances(null);
                        }
                        tpGlIndex++;
                        reportGlLoadProgress(moduleTypeId, tpGlIndex, validatedGls.size(), 30, 42);
                        continue;
                    }

                        FileProcessingResult fp = getPreloadedFile(preloadedFiles, SourceType.DESTINATION, gl.getId(), reconDateStr, sessionId, moduleType, gl, proceedOnFileMiss);
                        List<Transactions> txns = transactionsMapper(Optional.ofNullable(fp.getTransactions()).orElse(Collections.emptyList()), processingDate, SourceType.DESTINATION, moduleType, gl, tpConfigs, session);
                        allThirdPartyRecords.addAll(txns);
                        if (ReconType.BRANCH.equals(moduleType.getReconType())) {
                            List<GLBalance> branchBalances = balanceExtractor.extractBalancesPerBranch(moduleType, txns, SourceType.DESTINATION);
                            allGlBalances.addAll(branchBalances);
                            allGlBalances.addAll(resolveMissingBranchBalances(branchBalances, gl, SourceType.DESTINATION, processingDate, moduleType, session));
                        } else {
                            allGlBalances.addAll(balancesMapperFromResult(fp, processingDate, SourceType.DESTINATION, moduleType, gl, session));
                        }
                        if (proceedOnFileMiss) {
                            allGlBalances.addAll(resolveMissingFileBalances(gl, SourceType.DESTINATION, processingDate, moduleType, session, allGlBalances, reconDateStr));
                        }

                        List<ChargeIdentifier> charges = chargeIdentifierRepo.findByGlMaintenance_IdAndSourceType(gl.getId(), SourceType.DESTINATION);

                        if (!charges.isEmpty()) {
                            chargeIdentificationService.identifyCharges(txns, charges);
                        }

                        if (fp.getTransactions() != null) {
                            fp.getTransactions().clear();
                        }
                        fp.setBalances(null);
                        if (fp.getBalancesList() != null) {
                            fp.getBalancesList().clear();
                        }
                        tpGlIndex++;
                        reportGlLoadProgress(moduleTypeId, tpGlIndex, validatedGls.size(), 30, 42);
                }
            }
        }

        if (hasBridgeFile) {
           List<Long> glIds = validatedGls.stream().map(GlMaintenance::getId).toList();
            List<Transactions> allUnusedPreviousBridge = transactionsRepository.findUnusedBridgeRecordsByGlId(glIds);
            Map<Long, List<Transactions>> unusedBridgeByGl = allUnusedPreviousBridge.stream().collect(Collectors.groupingBy(t -> t.getGlMaintenance().getId()));

            int bridgeGlIndex = 0;
            for (GlMaintenance gl : validatedGls) {
                FileProcessingResult fp = getPreloadedFile(preloadedFiles, SourceType.BRIDGE, gl.getId(), reconDateStr, sessionId, moduleType, gl, false);

                List<ColumnConfig> glBridgeColumnConfigs = resolveBridgeColumnConfigs(gl,SourceType.SOURCE);
                glBridgeColumnConfigs.addAll(resolveBridgeColumnConfigs(gl, SourceType.DESTINATION));
                if (!glBridgeColumnConfigs.isEmpty() && fp.getTransactions() != null) {
                    populateBridgeExtractionValues(fp.getTransactions(), glBridgeColumnConfigs);
                }

                List<Transactions> bridgeFileRecords = transactionsMapper(Optional.ofNullable(fp.getTransactions()).orElse(Collections.emptyList()), processingDate, SourceType.BRIDGE, moduleType, gl, bridgeConfigs, session);

                bridgeFileRecords.forEach(t -> {
                    t.setGlMaintenance(gl);
                    bridgeRecords.add(t);
                });
                List<Transactions> unusedBridge = unusedBridgeByGl.getOrDefault(gl.getId(), Collections.emptyList());
                if (!glBridgeColumnConfigs.isEmpty()) {
                    reconstructBridgeExtractionValues(unusedBridge, glBridgeColumnConfigs);
                }
                bridgeRecords.addAll(unusedBridge);

                if (fp.getTransactions() != null) {
                    fp.getTransactions().clear();
                }
                fp.setBalances(null);
                if (fp.getBalancesList() != null) {
                    fp.getBalancesList().clear();
                }
                bridgeGlIndex++;
                reportGlLoadProgress(moduleTypeId, bridgeGlIndex, validatedGls.size(), 42, 45);
            }

            if (!bridgeRecords.isEmpty()) {
                Map<String, List<Transactions>> bridgeCompositeMap = new HashMap<>();
                Map<String, Transactions> bridgeTranIdToRecordMap = buildBridgeTranIdToRrnMap(bridgeRecords, bridgeCompositeMap);
                normalizeThirdPartyRrnWithBridge(allThirdPartyRecords, bridgeTranIdToRecordMap, bridgeCompositeMap, processingDate);
                bridgeRecords.stream().limit(5).forEach(record -> log.info("Bridge record: {}", record));
                log.info("Normalized TP RRN using Bridge tranId and composite fallback mapping");

                Map<String, Transactions> bridgeByJoinKey = bridgeRecords.stream()
                        .filter(t -> t.getBridgeJoinKeyValue() != null && !t.getBridgeJoinKeyValue().isBlank())
                        .collect(Collectors.toMap(Transactions::getBridgeJoinKeyValue, Function.identity(), (a, b) -> a));

                if (!bridgeByJoinKey.isEmpty()) {
                    backfillBridgeExtractedValues(allCoreRecords, bridgeByJoinKey);
                    backfillBridgeExtractedValues(allThirdPartyRecords, bridgeByJoinKey);
                }
            }
        }

        if (!allGlBalances.isEmpty() && !Objects.equals(moduleType.getReconType(), ReconType.PESALINK)) {
            List<GLBalance> balancesToSave = new ArrayList<>(allGlBalances);
            int balanceCount = balancesToSave.size();

            glBalanceService.saveBalances(balancesToSave)
                    .whenComplete((result, ex) -> {
                        if (ex != null) {
                            log.error("Failed to persist {} GL balance(s) for module={} date={}: {}",
                                    balanceCount, moduleType.getModuleName(), processingDate, ex.getMessage(), ex);
                        } else {
                            log.info("Saved {} GL balances for reconciliation date: {} (async)", balanceCount, processingDate);
                        }
                    });
        }
    }

    private GlMaintenance findGl(List<GlMaintenance> gls, SourceType sourceType){
        for (GlMaintenance gl : gls) {
            List<FileConfig> configs = fileConfigRepository.findAllByGlMaintenanceIdAndSourceType(gl.getId(), sourceType);
            if (configs != null && !configs.isEmpty()) {
                return gl;
            }
        }
        throw new ResourceValidationException("Can you configure atleast one valid file configuration for this combined logic path");
    }

    private GlMaintenance findGlForBalances(Balances balances, SourceType sourceType, FileConfig matched, Map<String, GlMaintenance> glNumberLookUpMap, Map<String, GlMaintenance> statementAccountLookupMap, GlMaintenance gl) {
        if (matched == null || !Boolean.TRUE.equals(matched.getMultipleBalances())) {
            return gl;
        }
        log.info("Account: {}, Opening Balance: {}, Closing Balance: {}", balances.getAccount(), balances.getOpeningBalance(), balances.getClosingBalance());

        if (balances == null || balances.getAccount() == null || balances.getAccount().isBlank()) {
            throw new ResourceValidationException(
                    "Unable to route balance to a GL — account is missing on a balance with tag='" +
                            (balances != null ? balances.getTag() : null) + "', but fileConfig='" + matched.getFileName() +
                            "' is marked multipleBalances=true.");
        }

        String account = balances.getAccount().trim().toUpperCase();
        boolean isCoreSide = SourceType.SOURCE.equals(sourceType);
        Map<String, GlMaintenance> lookupMap = isCoreSide ? glNumberLookUpMap : statementAccountLookupMap;
        String keyType = isCoreSide ? "glNumber" : "statementAccountNumber";

        GlMaintenance glm = lookupMap.get(account);
        if (glm == null) {
            throw new ResourceValidationException(
                    "Unable to route balance to a GL — no GL configured with " + keyType + "='" + account +
                            "' (tag='" + balances.getTag() + "').");
        }
        return glm;
    }

    private List<GLBalance> balancesMapperFromResult(FileProcessingResult result, Date reconDate, SourceType sourceType, ModuleType moduleType, GlMaintenance glMaintenance, ModuleSession session, Map<String, GlMaintenance> glNumberLookupMap, Map<String, GlMaintenance> statementAccountLookupMap) {

        if (result == null) return Collections.emptyList();

        List<TransactionRecord> rawTransactions = result.getTransactions();
        List<FileConfig> configs = fileConfigRepository.findAllByGlMaintenanceIdAndSourceType(glMaintenance.getId(), sourceType);

        List<Balances> balancesList = result.getBalancesList();
        if (balancesList != null && !balancesList.isEmpty()) {
            return balancesList.stream()
                    .filter(Objects::nonNull)
                    .flatMap(balance -> {
                        FileConfig matched = matchFileConfig(configs, balance);
                        GlMaintenance resolvedGl = findGlForBalances(balance, sourceType, matched, glNumberLookupMap, statementAccountLookupMap, glMaintenance);
                        boolean isCoreFile = hasCoreFileConfiguration(resolvedGl.getId(), sourceType);
                        return balancesMapper(balance, reconDate, sourceType, moduleType, resolvedGl, session, isCoreFile, rawTransactions, matched).stream();
                    })
                    .collect(Collectors.toList());
        }

        FileConfig matched = matchFileConfig(configs, result.getBalances());
        GlMaintenance resolvedGl = findGlForBalances(result.getBalances(), sourceType, matched, glNumberLookupMap, statementAccountLookupMap, glMaintenance);
        boolean isCoreFile = hasCoreFileConfiguration(resolvedGl.getId(), sourceType);
        return balancesMapper(result.getBalances(), reconDate, sourceType, moduleType, resolvedGl, session, isCoreFile, rawTransactions, matched);
    }

    private Map<String, Transactions> buildBridgeTranIdToRrnMap(List<Transactions> bridgeRecords, Map<String, List<Transactions>> bridgeCompositeMap) {

        return bridgeRecords.stream().map(tx -> {
                    String tranId = stripTailingZeros(tx.getTranId());
                    String compositeKey = buildCompositeKey(tx.getSenderAccount(), tx.getReceiverAccount(), tx.getTranAmount());
                    if (compositeKey != null) {
                        bridgeCompositeMap.computeIfAbsent(compositeKey, k -> new ArrayList<>()).add(tx);
                    }
                    return new AbstractMap.SimpleEntry<>(tranId, tx);
                })
                .filter(e -> e.getKey() != null)
                .collect(Collectors.toMap(
                        Map.Entry::getKey,
                        Map.Entry::getValue,
                        (existing, replacement) -> existing
                ));
    }


    private String buildCompositeKey(String sender, String receiver, BigDecimal amount) {
        if (sender == null || receiver == null || amount == null) {
            return null;
        }

        return sender.trim().toLowerCase() +
                '_' +
                receiver.trim().toLowerCase() +
                '_' +
                amount.stripTrailingZeros().toPlainString();
    }


    private void normalizeThirdPartyRrnWithBridge(List<Transactions> thirdPartyRecords, Map<String, Transactions> bridgeTranIdToRecordMap, Map<String, List<Transactions>> bridgeCompositeMap, Date processingDate) {

        for (Transactions tp : thirdPartyRecords) {

            String normalizedTpRrn = stripTailingZeros(tp.getRrn());
            Transactions bridgeRecord = null;

            if (normalizedTpRrn != null) {
                bridgeRecord = bridgeTranIdToRecordMap.get(normalizedTpRrn);
            }

            if (bridgeRecord == null) {
                if (tp.getSenderAccount() != null && tp.getReceiverAccount() != null && tp.getTranAmount() != null) {
                    String tpCompositeKey = buildCompositeKey(tp.getSenderAccount(), tp.getReceiverAccount(), tp.getTranAmount());
                    if (tpCompositeKey != null) {
                        List<Transactions> candidates = bridgeCompositeMap.get(tpCompositeKey);
                        if (candidates != null && !candidates.isEmpty()) {
                            bridgeRecord = candidates.stream()
                                    .filter(b -> !Boolean.TRUE.equals(b.getBridgeUsedFlag()))
                                    .findFirst()
                                    .orElse(null);
                        }
                    }
                }
            }

            if (bridgeRecord != null) {

                String bridgeRrn = stripTailingZeros(bridgeRecord.getRrn());

                tp.setRrn(bridgeRrn);

                // mark bridge as used
                bridgeRecord.setBridgeUsedFlag(true);
                bridgeRecord.setLastFlagged(LocalDate.ofInstant(processingDate.toInstant(), ZoneId.of("Africa/Nairobi")));
            }
        }
    }



    private String stripTailingZeros(String value) {
        if (value == null) return null;

        String trimmed = value.trim();
        if (trimmed.isEmpty()) return null;

        return trimmed.replaceFirst("^0+(?!$)", "");
    }

    /**
     * Pure config lookup (no file I/O) — resolves the "Extract from Bridge" column configs
     * declared on this GL's file of the given sourceType, so their bridgeColumnIndex /
     * comparisonBridgeColumnIndex can be applied against the bridge file's own rows.
     * Failures are logged and swallowed so a bad/missing config never blocks reconciliation.
     */
    private List<ColumnConfig> resolveBridgeColumnConfigs(GlMaintenance gl, SourceType sourceType) {
        List<ColumnConfig> bridgeColumns = new ArrayList<>();
        List<FileConfig> fileConfigs = fileConfigRepository.findAllByGlMaintenanceIdAndSourceTypeAndSessionIsNullAndStatus(gl.getId(), sourceType, true);
        for (FileConfig fileConfig : fileConfigs) {
            GFRProductConfigRequest request = GFRProductConfigRequest.builder()
                    .fileConfigId(fileConfig.getId())
                    .sourceType(sourceType)
                    .build();
            ReconTypeFileInfo fileInfo;
            try {
                fileInfo = reconTypeConfigProcessor.globalFileProcessor(
                        gl.getId(), sourceType, "Reconciliation", "Process", request);
            } catch (Exception e) {
                throw new ProductConfigNotFoundException(
                        "Bridge column config could not be resolved for GL '" + gl.getGlName()
                                + "' (fileConfigId=" + fileConfig.getId() + ", sourceType=" + sourceType
                                + "): " + e.getMessage());
            }
            if (fileInfo.getColumnConfigs() == null) continue;
            fileInfo.getColumnConfigs().values().stream()
                    .filter(ColumnConfig::isBridgeBased)
                    .forEach(bridgeColumns::add);
        }
        return bridgeColumns;
    }

    /**
     * For each bridge-file row (already parsed with the bridge file's own column configs),
     * reads (a) the join-key value from the column named comparisonBridgeColumnName and
     * (b) the payload value from the column named bridgeColumnName for every configured
     * bridge column — staging both on the TransactionRecord so transactionsMapper carries
     * them through onto the mapped Transactions. Rows missing either column simply
     * contribute no bridge value; they never abort the reconciliation.
     */
    private void populateBridgeExtractionValues(List<TransactionRecord> bridgeRows, List<ColumnConfig> bridgeColumnConfigs) {
        if (bridgeRows == null || bridgeRows.isEmpty() || bridgeColumnConfigs.isEmpty()) return;

        for (TransactionRecord row : bridgeRows) {
            Map<String, String> valuesByColumn = new HashMap<>();
            String joinKeyValue = null;

            for (ColumnConfig config : bridgeColumnConfigs) {
                if (joinKeyValue == null && config.getComparisonBridgeColumnName() != null) {
                    joinKeyValue = dynamicTransactionRecordBuilder.getFieldValueAsString(row, config.getComparisonBridgeColumnName());
                }
                if (config.getBridgeColumnName() != null) {
                    String value = dynamicTransactionRecordBuilder.getFieldValueAsString(row, config.getBridgeColumnName());
                    if (value != null) {
                        valuesByColumn.put(config.getColName(), value);
                    }
                }
            }

            if (joinKeyValue != null) {
                row.setBridgeJoinKeyValue(joinKeyValue);
            }
            if (!valuesByColumn.isEmpty()) {
                row.setBridgeValuesByColumn(valuesByColumn);
            }
        }
    }

    /**
     * Backfills every "Extract from Bridge" column on records that carry a bridgeJoinKeyValue
     * (set on their own row during parsing) by matching it against the bridge file's rows.
     */
    private void backfillBridgeExtractedValues(List<Transactions> targetRecords, Map<String, Transactions> bridgeByJoinKey) {
        if (targetRecords == null || targetRecords.isEmpty()) return;

        for (Transactions tx : targetRecords) {
            String joinKey = tx.getBridgeJoinKeyValue();
            if (joinKey == null || joinKey.isBlank()) continue;

            Transactions matchedBridge = bridgeByJoinKey.get(joinKey);
            if (matchedBridge == null || matchedBridge.getBridgeValuesByColumn() == null) continue;

            matchedBridge.getBridgeValuesByColumn().forEach((colName, value) -> setTransactionFieldByName(tx, colName, value));
        }
    }

    private static final Map<String, Field> TRANSACTIONS_FIELD_LOOKUP = buildTransactionsFieldLookup();

    private static Map<String, Field> buildTransactionsFieldLookup() {
        Map<String, Field> lookup = new HashMap<>();
        for (Field field : Transactions.class.getDeclaredFields()) {
            field.setAccessible(true);
            lookup.put(field.getName().toLowerCase(), field);
        }
        return lookup;
    }

    /**
     * Rebuilds the transient bridge-extraction staging values on carried-forward bridge
     * records loaded from the DB (transient fields don't survive persistence) by reading
     * the persisted fields their bridge columns were originally mapped to. Records saved
     * before a bridge column was configured hold null there and simply contribute nothing.
     */
    private void reconstructBridgeExtractionValues(List<Transactions> unusedBridgeRecords, List<ColumnConfig> bridgeColumnConfigs) {
        if (unusedBridgeRecords == null || unusedBridgeRecords.isEmpty() || bridgeColumnConfigs.isEmpty()) return;

        for (Transactions bridgeTx : unusedBridgeRecords) {
            Map<String, String> valuesByColumn = new HashMap<>();
            String joinKeyValue = null;

            for (ColumnConfig config : bridgeColumnConfigs) {
                if (joinKeyValue == null && config.getComparisonBridgeColumnName() != null) {
                    joinKeyValue = getTransactionFieldByName(bridgeTx, config.getComparisonBridgeColumnName());
                }
                if (config.getBridgeColumnName() != null) {
                    String value = getTransactionFieldByName(bridgeTx, config.getBridgeColumnName());
                    if (value != null) {
                        valuesByColumn.put(config.getColName(), value);
                    }
                }
            }

            if (joinKeyValue != null) {
                bridgeTx.setBridgeJoinKeyValue(joinKeyValue);
            }
            if (!valuesByColumn.isEmpty()) {
                bridgeTx.setBridgeValuesByColumn(valuesByColumn);
            }
        }
    }

    /**
     * Reads the named column's value off a persisted Transactions entity, rendered the same
     * way as {@link DynamicTransactionRecordBuilder#getFieldValueAsString} so join keys from
     * DB-loaded bridge records compare equal to keys from freshly parsed rows.
     */
    private String getTransactionFieldByName(Transactions tx, String colName) {
        if (colName == null || colName.isBlank()) return null;
        String resolvedFieldName = dynamicTransactionRecordBuilder.resolveColumnName(colName);
        Field field = resolvedFieldName != null
                ? TRANSACTIONS_FIELD_LOOKUP.get(resolvedFieldName.toLowerCase())
                : null;
        if (field == null) {
            field = TRANSACTIONS_FIELD_LOOKUP.get(colName.toLowerCase());
        }
        if (field == null) return null;
        try {
            Object value = field.get(tx);
            if (value == null) return null;
            if (value instanceof BigDecimal decimal) {
                return decimal.stripTrailingZeros().toPlainString();
            }
            String str = value.toString().trim();
            return str.isEmpty() ? null : str;
        } catch (Exception e) {
            log.warn("Bridge extraction: failed reading field '{}' off carried-forward bridge record: {}", colName, e.getMessage());
            return null;
        }
    }

    /**
     * Writes an extracted bridge value onto the named field of a Transactions entity.
     * Only String and BigDecimal targets are supported (the realistic set for bridge-mapped
     * columns); anything else is logged and skipped rather than risking a reflection crash.
     */
    private void setTransactionFieldByName(Transactions tx, String colName, String rawValue) {
        if (colName == null) return;
        Field field = TRANSACTIONS_FIELD_LOOKUP.get(colName.toLowerCase());
        if (field == null) {
            log.warn("Bridge extraction: no Transactions field named '{}' — skipping", colName);
            return;
        }
        try {
            if (field.getType().equals(String.class)) {
                field.set(tx, rawValue);
            } else if (field.getType().equals(BigDecimal.class)) {
                field.set(tx, rawValue == null || rawValue.isBlank() ? null : new BigDecimal(rawValue.trim()));
            } else {
                log.warn("Bridge extraction: unsupported field type {} for column '{}' — skipping", field.getType(), colName);
            }
        } catch (Exception e) {
            log.warn("Bridge extraction: failed to set field '{}' to '{}': {}", colName, rawValue, e.getMessage());
        }
    }

    private void mapCoreTransactionsToGl(List<Transactions> transactions, Map<String, GlMaintenance> glNumberLookupMap, List<Transactions> targetList) {
        for (Transactions t : transactions) {
            if (t.getGlAccount() == null || t.getGlAccount().isBlank()) {
                throw new ResourceValidationException(
                        "System is unable to route transaction to a GL — glAccount is missing. RRN=" + t.getRrn() + ", TranId=" + t.getTranId());
            }
            String normalizedGlAccount = t.getGlAccount().trim().toUpperCase();
            GlMaintenance mappedGl = glNumberLookupMap.get(normalizedGlAccount);
            if (mappedGl == null) {
                throw new ResourceValidationException(
                        "System is unable to route transaction to a GL — no GL configured with glNumber='" + normalizedGlAccount +
                                "'. RRN=" + t.getRrn() + ", TranId=" + t.getTranId());
            }
            t.setGlMaintenance(mappedGl);
            targetList.add(t);
        }
    }

    private void mapThirdPartyTransactionsToGl(List<Transactions> transactions, Map<String, GlMaintenance> statementAccountLookupMap, List<Transactions> targetList) {
        for (Transactions t : transactions) {
            if (t.getStatementAccount() == null || t.getStatementAccount().isBlank()) {
                throw new ResourceValidationException(
                        "System is unable to route transaction to a GL — statementAccount is missing. RRN=" + t.getRrn() + ", TranId=" + t.getTranId());
            }
            String normalizedStatementAccount = t.getStatementAccount().trim().toUpperCase();
            GlMaintenance mappedGl = statementAccountLookupMap.get(normalizedStatementAccount);
            if (mappedGl == null) {
                throw new ResourceValidationException(
                        "System is unable to route transaction to a GL — no GL configured with statementAccountNumber='" + normalizedStatementAccount +
                                "'. RRN=" + t.getRrn() + ", TranId=" + t.getTranId());
            }
            t.setGlMaintenance(mappedGl);
            targetList.add(t);
        }
    }

    private List<Transactions> getOutstandingTransactions(Long moduleTypeId, Date processingDate, ModuleSession session) {
        List<String> outstandingStatuses = reconStatusRepo.findReconStatusesToBeCarriedForward(moduleTypeId);
        boolean creditAmortizationEnabled = moduleTypeRepo.existsByIdAndCreditAmortizationEnabledTrue(moduleTypeId);
        if (outstandingStatuses.isEmpty()) {
            return Collections.emptyList();
        }
        if(creditAmortizationEnabled){
            return transactionsRepository.findOutstandingItemsByModuleAndStatusesForCreditAmortization(
                    moduleTypeId, outstandingStatuses, processingDate);
        }
        if (session != null) {
            return transactionsRepository.findOutstandingItemsByModuleAndStatusesAndSession(
                    moduleTypeId, outstandingStatuses, processingDate, session.getSessionOrder());
        }

        return transactionsRepository.findOutstandingItemsByModuleAndStatuses(
                moduleTypeId, outstandingStatuses, processingDate);
    }

    public record Validator(boolean isValid, String errorDescription) {
    }

    private List<Transactions> transactionsMapper(List<TransactionRecord> transactionRecords, Date reconDate, SourceType sourceType, ModuleType moduleType, GlMaintenance gl, List<PreprocessingConfigurations> preprocessingConfigs, ModuleSession session) {

        if (transactionRecords == null || transactionRecords.isEmpty()) {
            return Collections.emptyList();
        }

        Map<String, PreprocessingConfigurations> configByColumn = (preprocessingConfigs == null || preprocessingConfigs.isEmpty())
                ? Collections.emptyMap()
                : preprocessingConfigs.stream()
                .filter(PreprocessingConfigurations::getActive)
                .collect(Collectors.toMap(
                        c -> c.getColumnName().toLowerCase(),
                        Function.identity(),
                        (a, b) -> a
                ));

        return transactionRecords.stream()
                .filter(Objects::nonNull)
                .map(txn -> {
                    Transactions transaction = Transactions.builder()
                            .rrn(txn.getRrn())
                            .solId(txn.getSolId())
                            .customerAccount(txn.getCustomerAccount())
                            .accountNumber(txn.getAccountNumber())
                            .tranId(txn.getTranId())
                            .branch(formatBranch(txn.getBranch() != null ? txn.getBranch() : txn.getBranchCode()))
                            .tranDate(stringToDate(txn.getTranDate()))
                            .valueDate(stringToDate(txn.getValueDate()))
                            .commissionAmount(txn.getCommissionAmount())
                            .fxAmount(txn.getFxAmount())
                            .agentCode(txn.getAgentCode())
                            .refNum(txn.getRefNum())
                            .tranRemarks(txn.getTranRemarks())
                            .tranParticular(txn.getTranParticular())
                            .tranParticular2(txn.getTranParticular2())
                            .tranType(txn.getTranType())
                            .tranAmount(txn.getTranAmount())
                            .originalAmount(txn.getTranAmount())
                            .totalAmount(txn.getTotalAmount())
                            .feeAmount(txn.getFeeAmount())
                            .refCurrency(txn.getRefCurrency())
                            .accountCurrency(txn.getAccountCurrency())
                            .transactionCurrency(txn.getTransactionCurrency())
                            .rate(txn.getRate())
                            .channel(txn.getChannel())
                            .invoiceId(txn.getInvoiceId())
                            .consumerId(txn.getConsumerId())
                            .tranEventCode(txn.getTranEventCode())
                            .paymentTrackingId(txn.getPaymentTrackingId())
                            .tranStatus(txn.getTranStatus())
                            .statementAccount(txn.getStatementAccount())
                            .glAccount(txn.getGlAccount())
                            .phoneNumber(txn.getPhoneNumber())
                            .cardNumber(txn.getCardNumber())
                            .serialNumber(txn.getSerialNumber())
                            .runningBalance(txn.getRunningBal())
                            .openingBalance(txn.getOpeningBalance())
                            .closingBalance(txn.getClosingBalance())
                            .senderAccount(txn.getSenderAccount())
                            .receiverAccount(txn.getReceiverAccount())
                            .columnA(txn.getColumnA())
                            .columnB(txn.getColumnB())
                            .columnC(txn.getColumnC())
                            .columnD(txn.getColumnD())
                            .columnE(txn.getColumnE())
                            .columnF(txn.getColumnF())
                            .columnG(txn.getColumnG())
                            .columnH(txn.getColumnH())
                            .columnI(txn.getColumnI())
                            .columnJ(txn.getColumnJ())
                            .columnK(txn.getColumnK())
                            .columnL(txn.getColumnL())
                            .columnM(txn.getColumnM())
                            .columnN(txn.getColumnN())
                            .columnO(txn.getColumnO())
                            .columnP(txn.getColumnP())
                            .columnQ(txn.getColumnQ())
                            .columnR(txn.getColumnR())
                            .columnS(txn.getColumnS())
                            .columnT(txn.getColumnT())
                            .columnU(txn.getColumnU())
                            .columnV(txn.getColumnV())
                            .columnW(txn.getColumnW())
                            .columnX(txn.getColumnX())
                            .columnY(txn.getColumnY())
                            .columnZ(txn.getColumnZ())
                            .bridgeJoinKeyValue(txn.getBridgeJoinKeyValue())
                            .bridgeValuesByColumn(txn.getBridgeValuesByColumn())
                            .reconDate(reconDate)
                            .source(sourceType)
                            .lastCheckedDate(reconDate)
                            .lastCheckedSessionId(session==null?null:session.getId())
                            .moduleType(moduleType)
                            .glMaintenance(gl)
                            .session(session)
                            .uniqueRef(UUID.randomUUID().toString())
                            .build();


                    if (FileConfig.FileType.FLOAT.name().equalsIgnoreCase(txn.getFileType())) {
                        transaction.setStatus(CONSTANTS.FLOAT);
                        transaction.setIsExcludedInRecon(true);
                    }
                    if (!configByColumn.isEmpty()) {
                        configByColumn.forEach((col, config) ->
                                applyToColumn(transaction, col, config.getOperation(), config.getOperationValue()));
                    }
                    return transaction;
                })
                .collect(Collectors.toCollection(ArrayList::new));
    }
    public static String formatBranch(String branch) {
        if (branch == null || branch.trim().isEmpty()) {
            return branch;
        }
        branch = branch.trim();

        if (branch.length() < 3) {
            return String.format("%03d", Integer.parseInt(branch));
        }

        return branch;
    }


    private List<GLBalance> balancesMapperFromResult(FileProcessingResult result, Date reconDate,
                                                     SourceType sourceType, ModuleType moduleType, GlMaintenance glMaintenance,
                                                     ModuleSession session) {

        if (result == null) return Collections.emptyList();

        boolean isCoreFile = hasCoreFileConfiguration(glMaintenance.getId(), sourceType);
        List<TransactionRecord> rawTransactions = result.getTransactions();
        List<FileConfig> configs = fileConfigRepository.findAllByGlMaintenanceIdAndSourceType(glMaintenance.getId(), sourceType);

        List<Balances> balancesList = result.getBalancesList();
        if (balancesList != null && !balancesList.isEmpty()) {
            return balancesList.stream()
                    .filter(Objects::nonNull)
                    .flatMap(balance -> {
                        FileConfig matched = matchFileConfig(configs, balance);
                        return balancesMapper(balance, reconDate, sourceType, moduleType,
                                glMaintenance, session, isCoreFile, rawTransactions, matched).stream();
                    })
                    .collect(Collectors.toList());
        }

        FileConfig matched = matchFileConfig(configs, result.getBalances());
        return balancesMapper(result.getBalances(), reconDate, sourceType, moduleType, glMaintenance, session, isCoreFile, rawTransactions, matched);
    }

    private List<GLBalance> balancesMapper(Balances balances, Date reconDate, SourceType sourceType, ModuleType moduleType, GlMaintenance glMaintenance, ModuleSession session, Map<String, GlMaintenance> glNumberLookupMap, Map<String, GlMaintenance> statementAccountLookupMap) {

        FileConfig matched = resolveFileConfig(glMaintenance.getId(), sourceType, balances);
        GlMaintenance resolvedGl = findGlForBalances(balances, sourceType, matched, glNumberLookupMap, statementAccountLookupMap, glMaintenance);
        return balancesMapper(balances, reconDate, sourceType, moduleType, resolvedGl, session, false, null, matched);
    }

    private List<GLBalance> balancesMapper(Balances balances, Date reconDate, SourceType sourceType, ModuleType moduleType, GlMaintenance glMaintenance, ModuleSession session, boolean isCoreFile, List<TransactionRecord> tr, FileConfig fileConfig) {

        if (balances == null) {
            log.warn("No balances found for GL={}, source={}, date={}", glMaintenance.getGlName(), sourceType, reconDate);
            return Collections.emptyList();
        }

        Double opening = balances.getOpeningBalance();
        Double closing = balances.getClosingBalance();

        if (isCoreFile) {
            boolean balancesAreZeroOrNull = (opening == null || opening == 0.0) && (closing == null || closing == 0.0);
            boolean transactionsEmpty = tr == null || tr.isEmpty();

            if (balancesAreZeroOrNull && transactionsEmpty
                    && !Boolean.TRUE.equals(moduleType.getSkipBalanceCarryForward())) {
                log.info("CORE file for GL={} sourceType={} has empty transactions and zero balances on {}. " +
                        "Fetching previous day closing balance.", glMaintenance.getGlName(), sourceType, reconDate);

                Optional<GLBalance> previous = gLBalanceRepository.findTopByGlMaintenance_IdAndSourceTypeAndReconDateLessThanOrderByReconDateDesc(glMaintenance.getId(), sourceType, reconDate);

                if (previous.isPresent()) {
                    Double prevClosing = previous.get().getClosingBalance();
                    opening = prevClosing;
                    closing = prevClosing;
                    log.info("GL={} sourceType={}: using previous closing={} as today's opening and closing.",
                            glMaintenance.getGlName(), sourceType, prevClosing);
                } else {
                    log.warn("GL={} sourceType={}: no previous balance found. Skipping to avoid saving 0.0.",
                            glMaintenance.getGlName(), sourceType);
                    return Collections.emptyList();
                }
            }
        }

        GLBalance glBalance = GLBalance.builder()
                .glAccount(balances.getAccount() != null ? balances.getAccount() : glMaintenance.getGlNumber())
                .openingBalance(opening != null ? opening : 0.0)
                .closingBalance(closing != null ? closing : 0.0)
                .reconDate(reconDate)
                .sourceType(sourceType)
                .fileType(balances.getFileType())
                .tag(balances.getTag())
                .moduleType(moduleType)
                .session(session)
                .glMaintenance(glMaintenance)
                .fileConfig(fileConfig)
                .build();

        return List.of(glBalance);
    }

    private FileConfig matchFileConfig(List<FileConfig> configs, Balances balances) {
        if (balances == null || balances.getTag() == null || configs == null || configs.isEmpty()) {
            return null;
        }
        String tag = balances.getTag().trim();
        return configs.stream()
                .filter(fc -> {
                   if (fc.getFileName() == null) {
                       return false;
                   }
                   String cFileName = fc.getFileName().replaceAll("\\{.*?\\}", "").trim();
                   return !cFileName.isEmpty() && tag.contains(cFileName);
                })
                .findFirst()
                .orElse(null);
    }

    private FileConfig resolveFileConfig(Long glId, SourceType sourceType, Balances balances) {
        if (balances == null) return null;
        List<FileConfig> configs = fileConfigRepository.findAllByGlMaintenanceIdAndSourceType(glId, sourceType);
        return matchFileConfig(configs, balances);
    }


    public Date stringToDate(String s) {
        if (s == null) return null;
        String input = s.trim();
        if (input.isEmpty()) return null;

        try {
            Date parsed = DateParserUtils.parseDate(input);
            if (parsed != null) {
                return normalizeToDateOnly(parsed);
            }
        } catch (Exception ignored) {
        }

        String[] patterns = new String[]{
                "yyyy-MM-dd", "dd/MM/yyyy", "MM/dd/yyyy", "yyyy/MM/dd",
                "dd-MM-yyyy", "MM-dd-yyyy", "dd MMM yyyy", "MMM dd, yyyy",
                "dd.MM.yyyy", "yyyy.MM.dd", "dd MMMM yyyy", "yyyyMMdd",
                "dd/MM/yy", "MM/dd/yy", "dd-MM-yy", "yy-MM-dd"
        };
        for (String p : patterns) {
            try {
                SimpleDateFormat sdf = new SimpleDateFormat(p, Locale.ENGLISH);
                sdf.setLenient(false);
                Date parsed = sdf.parse(input);
                if (parsed != null) {
                    return normalizeToDateOnly(parsed);
                }
            } catch (Exception ignored) {
            }
        }

        if (input.matches("^\\d{10,13}$")) {
            try {
                long ts = Long.parseLong(input);
                if (input.length() == 10) ts = ts * 1000L;
                return normalizeToDateOnly(new Date(ts));
            } catch (Exception ignored) {
            }
        }

        return null;
    }

    private Date normalizeToDateOnly(Date dateTime) {
        Calendar cal = Calendar.getInstance();
        cal.setTime(dateTime);
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return cal.getTime();
    }

    public <T> EntityResponse<T> validatePreconditions(Date reconDate, ModuleType moduleType, ModuleSession session, PreConditionAction action) {
        if (checkReconAlreadyDone(reconDate, moduleType, session)) {
            String sessionLabel = session != null ? " (session: " + session.getSessionName() + ")" : "";
            EntityResponse<T> entityResponse = new EntityResponse<>();
            entityResponse.setMessage("A reconciliation record already exists for" + reconDate + sessionLabel + ".");
            entityResponse.setStatusCode(409);
            entityResponse.setReconDate(reconDate);
            entityResponse.setReconStatus(false);

            return entityResponse;
        } else {
            try {
                checkPreviousReconExists(reconDate, moduleType, session);
            } catch (RuntimeException e) {

                EntityResponse<T> entityResponse = new EntityResponse<>();
                entityResponse.setMessage(e.getMessage());
                entityResponse.setStatusCode(400);
                entityResponse.setReconDate(reconDate);
                entityResponse.setReconStatus(false);

                return entityResponse;
            }
        }

        if (moduleType.getHasVarianceCheck() && Objects.equals(action, PreConditionAction.RECON)) {
            String reconDateString = formatReconDate(reconDate);
            LocalDate date = parseLocalDate(reconDateString);

            if (Objects.isNull(date) || !varianceCalculationRepo.existsByReconDateAndGlMaintenance_ModuleType_Id(date, moduleType.getId())) {
                EntityResponse<T> entityResponse = new EntityResponse<>();
                entityResponse.setMessage("Kindly ensure variance check has been done before proceeding to reconciliation!");
                entityResponse.setStatusCode(400);
                entityResponse.setReconDate(reconDate);
                entityResponse.setReconStatus(false);

                return entityResponse;
            }

        }

        return null;
    }


    public boolean checkReconAlreadyDone(Date reconDate, ModuleType moduleType, ModuleSession session) {
        if (session != null) {
            return reconMgtRepo.findByModuleTypeAndStatusAndReconDateAndSession(
                    moduleType, ReconMgtStatus.COMPLETED, reconDate, session).isPresent();
        }
        return reconMgtRepo.findByModuleTypeAndStatusAndReconDate(moduleType, ReconMgtStatus.COMPLETED, reconDate).isPresent();
    }

    public void checkPreviousReconExists(Date reconDate, ModuleType moduleType, ModuleSession session) {


        if (session != null) {
            boolean isFirstRecon = !reconMgtRepo.existsByModuleTypeAndSessionAndStatus(
                    moduleType, session, ReconMgtStatus.COMPLETED);
            if (isFirstRecon) {
                return;
            }

            boolean previousSessionSameDayExists = reconMgtRepo.existsByReconDateAndModuleTypeAndSession_SessionOrderAndStatus(reconDate, moduleType, session.getSessionOrder() - 1, ReconMgtStatus.COMPLETED);
            if (previousSessionSameDayExists) {
                return;
            }
            boolean dayAlreadyStarted = reconMgtRepo.existsByReconDateAndModuleType(reconDate, moduleType);

            if (session.getSessionOrder() > 1 && dayAlreadyStarted) {
                String lastReconDate = getLastReconDate(moduleType, session);
                throw new ResourceValidationException(
                        "Session '" + session.getSessionName() + "' cannot run yet. " +
                                "This day has already been started — sessions must be completed in order. " +
                                "Session (order " + (session.getSessionOrder() - 1) + ") is not yet completed. " +
                                "Last completed recon date: " + lastReconDate);
            }

            if (session.getSessionOrder() != 1) {
                String lastReconDate = getLastReconDate(moduleType, session);
                throw new ResourceValidationException(
                        "Session '" + session.getSessionName() + "' cannot be the first session " +
                                "run on " + reconDate + ". Each day must begin with session order 1. " +
                                "Last completed recon date: " + lastReconDate);
            }

            List<ModuleSession> allSessions = sessionRepository.findByModuleType_IdOrderBySessionOrderAsc(moduleType.getId());
            ModuleSession lastSession = allSessions.getLast();

            LocalDate current = reconDate.toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
            LocalDate expectedPrevBusinessDay = current.minusDays(1);
            while (isWeekend(expectedPrevBusinessDay)) {
                expectedPrevBusinessDay = expectedPrevBusinessDay.minusDays(1);
            }
            Date expectedPrevDate = Date.from(expectedPrevBusinessDay.atStartOfDay(ZoneId.systemDefault()).toInstant());

            boolean prevBusinessDayFullyComplete = reconMgtRepo.existsByReconDateAndModuleTypeAndSession_SessionOrderAndStatus(expectedPrevDate, moduleType, lastSession.getSessionOrder(), ReconMgtStatus.COMPLETED);
            if (prevBusinessDayFullyComplete) {
                return;
            }

            Optional<Date> mostRecentFullyCompletedDay = reconMgtRepo.findMostRecentFullyCompletedDay(moduleType, lastSession.getSessionOrder(), ReconMgtStatus.COMPLETED, reconDate);
            if (mostRecentFullyCompletedDay.isPresent()) {
                return;
            }

            String lastReconDate = getLastReconDate(moduleType, session);
            throw new ResourceValidationException(
                    "Cannot start reconciliation for " + reconDate +
                            " — no previously fully completed day was found for this module. " +
                            "Ensure all sessions are completed for at least one prior date. " +
                            "Last completed recon date: " + lastReconDate);

        } else {

            LocalDate current = reconDate.toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
            Date previousDate = Date.from(
                    current.minusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant());

            boolean isFirstRecon = !reconMgtRepo.existsByModuleTypeAndStatus(
                    moduleType, ReconMgtStatus.COMPLETED);
            if (!isFirstRecon) {
                boolean previousExists = reconMgtRepo.existsByReconDateAndModuleTypeAndStatus(
                        previousDate, moduleType, ReconMgtStatus.COMPLETED);
                if (!previousExists) {
                    String lastReconDate = getLastReconDate(moduleType, null);
                    throw new RuntimeException(
                            "The reconciliation for the previous day is not available. " +
                                    "Reconciliations must be performed sequentially. " +
                                    "The last initiated reconciliation date is " + lastReconDate);
                }
            }
        }
    }

    private boolean isWeekend(LocalDate date) {
        DayOfWeek day = date.getDayOfWeek();
        return day == DayOfWeek.SATURDAY || day == DayOfWeek.SUNDAY;
    }

    public String getLastReconDate(ModuleType moduleType, ModuleSession session) {
        Optional<ReconMgt> lastReconOpt = session != null
                ? reconMgtRepo.findTopByModuleType_IdAndStatusAndSession_IdOrderByReconDateDesc(
                moduleType.getId(), ReconMgtStatus.COMPLETED, session.getId())
                : reconMgtRepo.findTopByModuleType_IdAndStatusOrderByReconDateDesc(
                moduleType.getId(), ReconMgtStatus.COMPLETED);
        Optional<Date> lastReconDateOpt = lastReconOpt.map(ReconMgt::getReconDate);
        return lastReconDateOpt
                .map(date -> new SimpleDateFormat("yyyy-MM-dd").format(date))
                .orElse(null);
    }


    public boolean checkReconAlreadyExists(Date reconDate, Long moduleTypeId, Long sessionId) {
        ModuleType moduleType = moduleTypeRepo.findById(moduleTypeId).orElseThrow();
        if (sessionId != null) {
            return reconMgtRepo.existsByReconDateAndModuleType_IdAndSession_Id(reconDate, moduleTypeId, sessionId);
        }
        return reconMgtRepo.existsByReconDateAndModuleTypeAndStatus(reconDate, moduleType, ReconMgtStatus.COMPLETED);
    }


    public void keepOutstandingStatusesOnce(ModuleType moduleType, Transactions txn, String newStatus, Date reconDate, Long sessionId) {
        if (Boolean.TRUE.equals(moduleType.getCreditAmortizationEnabled())) {

            if (txn.getCreditAmortizationTrackers() == null) {
                txn.setCreditAmortizationTrackers(new ArrayList<>());
            }
            CreditAmortizationTracker tracker = txn.getCreditAmortizationTrackers().stream()
                    .filter(t -> Objects.equals(txn.getTranAmount(), t.getTranAmount()))
                    .findFirst()
                    .orElse(null);
            
            if (tracker != null){
                tracker.setCounter(tracker.getCounter() + 1);
                tracker.setLastSeenDate(reconDate);

            } else {
                BigDecimal previousAmount = txn.getCreditAmortizationTrackers().isEmpty() ? txn.getOriginalAmount() : txn.getCreditAmortizationTrackers().getFirst().getTranAmount();
                txn.getCreditAmortizationTrackers().add(
                        CreditAmortizationTracker.builder()
                                .firstSeenDate(reconDate)
                                .lastSeenDate(reconDate)
                                .counter(1)
                                .transaction(txn)
                                .previousAmount(previousAmount)
                                .status(newStatus)
                                .reconDate(reconDate)
                                .tranAmount(txn.getTranAmount())
                                .build()
                );
            }

        }else{
            if (txn.getOutstandingTrackers() == null) {
                txn.setOutstandingTrackers(new ArrayList<>());
            }
            NewOutstandingTracker tracker = txn.getOutstandingTrackers().stream()
                    .filter(t -> newStatus.equals(t.getStatus()))
                    .findFirst()
                    .orElse(null);
            if (tracker != null) {
                tracker.setCounter(tracker.getCounter() + 1);
                tracker.setLastSeenDate(reconDate);
                tracker.setLastSeenSessionId(sessionId);
            } else {
                txn.getOutstandingTrackers().add(
                        NewOutstandingTracker.builder()
                                .transaction(txn)
                                .status(newStatus)
                                .firstSeenDate(reconDate)
                                .lastSeenDate(reconDate)
                                .lastSeenSessionId(sessionId)
                                .firstSeenSessionId(sessionId)
                                .counter(1)
                                .build()
                );
            }
        }


    }

    public ModuleSession resolveAndValidateSession(ModuleType moduleType, Long sessionId, ModuleSessionRepository sessionRepository) {
        boolean hasSessions = Boolean.TRUE.equals(moduleType.getHasSessions());

        if (hasSessions) {
            if (sessionId == null) {
                throw new ResourceValidationException("This module requires a session. Please provide a valid session. Available sessions: " +
                                sessionRepository.findByModuleType_Id(moduleType.getId())
                                        .stream()
                                        .map(s -> s.getId() + "=" + s.getSessionName())
                                        .collect(Collectors.joining(", "))
                );
            }
            boolean sessionBelongsToModule = sessionRepository
                    .existsByIdAndModuleType_Id(sessionId, moduleType.getId());

            if (!sessionBelongsToModule) {
                throw new ResourceValidationException("Session ID " + sessionId + " does not belong to module: " + moduleType.getModuleName() + ". Valid sessions: " + sessionRepository.findByModuleType_Id(moduleType.getId())
                        .stream()
                        .map(s -> s.getId() + "=" + s.getSessionName())
                        .collect(Collectors.joining(", "))
                );
            }
            return sessionRepository.findById(sessionId).orElseThrow(() -> new ResourceValidationException("Unknown session"));

        } else {
            if (sessionId != null) {
                throw new ResourceValidationException("Module '" + moduleType.getModuleName() + "' does not support sessions. ");
            }
            return null;
        }
    }

    private FileProcessingResult safeProcessFile(SourceType sourceType, Long glId, String reconDateStr, Long sessionId, ModuleType moduleType, GlMaintenance gl, boolean proceedOnFileMiss) throws Exception {

        List<FileConfig> fileConfigs = fileConfigRepository.findAllByGlMaintenanceIdAndSourceType(gl.getId(), sourceType);
        if (fileConfigs.isEmpty()) {
            throw new ResourceValidationException("No file configuration found for source type :" + sourceType);
        }

        try {
            return transactionFilePreview.processReconciliationFileWithBalances(sourceType, glId, reconDateStr, sessionId, moduleType, proceedOnFileMiss);
        } catch (FileNotFoundException f) {
            boolean hasCoreFile = fileConfigs.stream()
                    .anyMatch(fc -> fc.getFileType().equals(FileConfig.FileType.CORE));
            if (hasCoreFile) {
                throw f;
            }
            if (!Boolean.TRUE.equals(gl.getAllowFileMiss())) {
                throw f;
            }
            String[] missingFileNames = f.getMessage().split("\n");
            List<FileMissChoiceException.MissingFileInfo> infos = Arrays.stream(missingFileNames)
                    .map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .map(name -> new FileMissChoiceException.MissingFileInfo(name, gl.getId(), gl.getGlName()))
                    .toList();
            throw new FileMissChoiceException(infos);
        }
    }

    private void preflightRequiredReconFiles(
            List<GlMaintenance> validatedGls,
            String reconDateStr,
            Long sessionId,
            ModuleType moduleType,
            boolean isCoreCombined,
            boolean isThirdPartyCombined,
            boolean hasBridgeFile,
            boolean isControlledGl,
            boolean proceedOnFileMiss,
            Map<Long, ReconData> cachedReconData
    ) throws Exception {
        Map<FileReadKey, FileReadRequirement> requirements = collectFileReadRequirements(validatedGls, moduleType, isCoreCombined, isThirdPartyCombined, hasBridgeFile, isControlledGl, proceedOnFileMiss, cachedReconData);

        if (requirements.isEmpty()) {
            return;
        }

        List<String> hardMissingFiles = new ArrayList<>();
        List<FileMissChoiceException.MissingFileInfo> optionalMissingFiles = new ArrayList<>();

        for (FileReadRequirement requirement : requirements.values()) {
            List<String> missingFiles = transactionFilePreview.findMissingReconciliationFiles(
                    requirement.sourceType(),
                    requirement.gl().getId(),
                    reconDateStr,
                    sessionId,
                    moduleType
            );

            if (missingFiles.isEmpty() || requirement.proceedOnFileMiss()) {
                continue;
            }

            if (isHardRequiredFile(requirement.sourceType(), requirement.gl())) {
                hardMissingFiles.addAll(missingFiles);
                continue;
            }

            missingFiles.stream()
                    .map(String::trim)
                    .filter(fileName -> !fileName.isBlank())
                    .map(fileName -> new FileMissChoiceException.MissingFileInfo(fileName, requirement.gl().getId(), requirement.gl().getGlName()))
                    .forEach(optionalMissingFiles::add);
        }

        if (!hardMissingFiles.isEmpty()) {
            throw new FileNotFoundException(String.join("\n", hardMissingFiles));
        }

        if (!optionalMissingFiles.isEmpty()) {
            throw new FileMissChoiceException(optionalMissingFiles);
        }
    }

    private Map<FileReadKey, CompletableFuture<FileProcessingResult>> preloadRequiredReconFiles(
            List<GlMaintenance> validatedGls,
            String reconDateStr,
            Long sessionId,
            ModuleType moduleType,
            boolean isCoreCombined,
            boolean isThirdPartyCombined,
            boolean hasBridgeFile,
            boolean isControlledGl,
            boolean proceedOnFileMiss,
            Map<Long, ReconData> cachedReconData
    ) {
        Map<FileReadKey, FileReadRequirement> requirements = collectFileReadRequirements(validatedGls, moduleType, isCoreCombined, isThirdPartyCombined, hasBridgeFile, isControlledGl, proceedOnFileMiss, cachedReconData);
        if (requirements.isEmpty()) {
            return Collections.emptyMap();
        }

        int threadCount = Math.min(4, requirements.size());
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        Map<FileReadKey, CompletableFuture<FileProcessingResult>> futures = new LinkedHashMap<>();
        requirements.forEach((key, requirement) -> futures.put(key, CompletableFuture.supplyAsync(() -> {
            try {
                return safeProcessFile(requirement.sourceType(), requirement.gl().getId(), reconDateStr, sessionId, moduleType, requirement.gl(), requirement.proceedOnFileMiss());
            } catch (Exception e) {
                throw new FileReadRuntimeException(e);
            }
        }, executor)));
        executor.shutdown();
        return futures;
    }

    private Map<FileReadKey, FileReadRequirement> collectFileReadRequirements(
            List<GlMaintenance> validatedGls,
            ModuleType moduleType,
            boolean isCoreCombined,
            boolean isThirdPartyCombined,
            boolean hasBridgeFile,
            boolean isControlledGl,
            boolean proceedOnFileMiss,
            Map<Long, ReconData> cachedReconData
    ) {
        Map<FileReadKey, FileReadRequirement> requirements = new LinkedHashMap<>();

        if (isCoreCombined) {
            GlMaintenance firstGl = validatedGls.getFirst();
            if (!hasCachedTransactions(cachedReconData, firstGl.getId())) {
                addFileRequirement(requirements, SourceType.SOURCE, firstGl, proceedOnFileMiss);
            }
        } else {
            for (GlMaintenance gl : validatedGls) {
                if (hasCachedTransactions(cachedReconData, gl.getId())) {
                    continue;
                }
                if (Objects.equals(moduleType.getReconType(), ReconType.NOSTROS) && (Objects.isNull(gl.getGlNumber()) || gl.getGlNumber().isBlank())) {
                    continue;
                }
                addFileRequirement(requirements, SourceType.SOURCE, gl, proceedOnFileMiss);
            }
        }

        if (!Objects.equals(moduleType.getReconType(), ReconType.NOSTROS) && !isControlledGl) {
            if (isThirdPartyCombined) {
                GlMaintenance firstGl = validatedGls.getFirst();
                if (!hasCachedTransactions(cachedReconData, firstGl.getId())) {
                    addFileRequirement(requirements, SourceType.DESTINATION, firstGl, proceedOnFileMiss);
                }
            } else {
                for (GlMaintenance gl : validatedGls) {
                    if (!hasCachedTransactions(cachedReconData, gl.getId())) {
                        addFileRequirement(requirements, SourceType.DESTINATION, gl, proceedOnFileMiss);
                    }
                }
            }
        }

        if (hasBridgeFile) {
            for (GlMaintenance gl : validatedGls) {
                addFileRequirement(requirements, SourceType.BRIDGE, gl, false);
            }
        }

        return requirements;
    }

    private FileProcessingResult getPreloadedFile(
            Map<FileReadKey, CompletableFuture<FileProcessingResult>> preloadedFiles,
            SourceType sourceType,
            Long glId,
            String reconDateStr,
            Long sessionId,
            ModuleType moduleType,
            GlMaintenance gl,
            boolean proceedOnFileMiss
    ) throws Exception {
        CompletableFuture<FileProcessingResult> future = preloadedFiles.get(new FileReadKey(sourceType, glId));
        if (future == null) {
            return safeProcessFile(sourceType, glId, reconDateStr, sessionId, moduleType, gl, proceedOnFileMiss);
        }

        try {
            return future.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw e;
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof FileReadRuntimeException fileReadRuntimeException) {
                Throwable original = fileReadRuntimeException.getCause();
                if (original instanceof Exception exception) {
                    throw exception;
                }
            }
            if (cause instanceof Exception exception) {
                throw exception;
            }
            throw new RuntimeException(cause);
        }
    }

    private boolean hasCachedTransactions(Map<Long, ReconData> cachedReconData, Long glId) {
        ReconData cached = cachedReconData.get(glId);
        return cached != null && cached.getTransactionData() != null;
    }

    private void addFileRequirement(Map<FileReadKey, FileReadRequirement> requirements, SourceType sourceType, GlMaintenance gl, boolean proceedOnFileMiss) {
        requirements.putIfAbsent(new FileReadKey(sourceType, gl.getId()), new FileReadRequirement(sourceType, gl, proceedOnFileMiss));
    }

    private boolean isHardRequiredFile(SourceType sourceType, GlMaintenance gl) {
        if (SourceType.BRIDGE.equals(sourceType)) {
            return true;
        }
        List<FileConfig> fileConfigs = fileConfigRepository.findAllByGlMaintenanceIdAndSourceType(gl.getId(), sourceType);
        boolean hasCoreFile = fileConfigs.stream()
                .anyMatch(fc -> fc.getFileType().equals(FileConfig.FileType.CORE));
        return hasCoreFile || !Boolean.TRUE.equals(gl.getAllowFileMiss());
    }

    private record FileReadKey(SourceType sourceType, Long glId) {}

    private record FileReadRequirement(SourceType sourceType, GlMaintenance gl, boolean proceedOnFileMiss) {}

    private static class FileReadRuntimeException extends RuntimeException {
        private FileReadRuntimeException(Throwable cause) {
            super(cause);
        }
    }

    private List<GLBalance> balancesMapper(Balances balances, Date reconDate, SourceType sourceType,
                                           ModuleType moduleType, GlMaintenance glMaintenance, ModuleSession session) {

        FileConfig matched = resolveFileConfig(glMaintenance.getId(), sourceType, balances);
        return balancesMapper(balances, reconDate, sourceType, moduleType, glMaintenance,
                session, false, null, matched);
    }

    private boolean hasCoreFileConfiguration(Long glId, SourceType sourceType) {
        return fileConfigRepository.findAllByGlMaintenanceIdAndSourceType(glId, sourceType).stream().anyMatch(fc -> fc.getFileType().equals(FileConfig.FileType.CORE));
    }

    private List<GLBalance> resolveMissingFileBalances(GlMaintenance gl, SourceType sourceType, Date reconDate, ModuleType moduleType, ModuleSession session, List<GLBalance> existingBalances, String reconDateStr) {

        List<GLBalance> resolvedBalances = new ArrayList<>();

        List<FileConfig> fileConfigs = fileConfigRepository.findAllByGlMaintenanceIdAndSourceType(gl.getId(), sourceType)
                .stream()
//                .filter(fc -> fc.getFileHasDate() != null && fc.getFileHasDate())
                .toList();

        for (FileConfig fc : fileConfigs) {
            boolean alreadySavedToday = existingBalances.stream().anyMatch(b ->
                    b.getFileConfig() != null &&
                            Objects.equals(b.getFileConfig().getId(), fc.getId()) &&
                            Objects.equals(
                                    b.getGlMaintenance() != null ? b.getGlMaintenance().getId() : null,
                                    gl.getId()
                            )
            );

            if (alreadySavedToday) {
                continue;
            }

            Optional<GLBalance> previous = gLBalanceRepository.findTopByGlMaintenance_IdAndSourceTypeAndFileConfig_IdAndReconDateLessThanOrderByReconDateDesc(gl.getId(), sourceType, fc.getId(), reconDate);

            if (previous.isEmpty()) {
                log.warn("No previous balance found for GL={} fileConfig={}, cannot carry forward.",
                        gl.getGlName(), fc.getFileName());
                continue;
            }

            GLBalance prev = previous.get();
            Double prevClosing = prev.getClosingBalance();

            boolean hasDateFormat = fc.getFileHasDate() && fc.getFileDateFormat() != null && !fc.getFileDateFormat().isEmpty();

            String todayTag = hasDateFormat?rebuildTagWithDate(prev.getTag(), prev.getReconDate(), reconDate, fc.getFileDateFormat()): transactionFilePreview.resolveFileName(fc.getFileName(), reconDateStr, null);

            log.info("File miss for GL={} fileConfig={} oldTag={} newTag={} → carrying forward closing={}",
                    gl.getGlName(), fc.getFileName(), prev.getTag(), todayTag, prevClosing);

            GLBalance carried = GLBalance.builder()
                    .glAccount(gl.getGlNumber())
                    .glMaintenance(gl)
                    .moduleType(moduleType)
                    .reconDate(reconDate)
                    .sourceType(sourceType)
                    .session(session)
                    .fileType(prev.getFileType())
                    .tag(todayTag)
                    .fileConfig(fc)
                    .openingBalance(prevClosing)
                    .closingBalance(prevClosing)
                    .build();

            resolvedBalances.add(carried);
        }

        return resolvedBalances;
    }

    private String rebuildTagWithDate(String previousTag, Date previousReconDate, Date newReconDate, String configuredDateFormat) {
        if (previousTag == null) return null;
        try {
            if (configuredDateFormat != null && !configuredDateFormat.isBlank()) {
                SimpleDateFormat sdf = new SimpleDateFormat(configuredDateFormat);
                String oldDateStr = sdf.format(previousReconDate);
                String newDateStr = sdf.format(newReconDate);
                if (previousTag.contains(oldDateStr)) {
                    return previousTag.replace(oldDateStr, newDateStr);
                }
            }
            for (String fmt : new String[]{"yyyyMMdd", "yyyy-MM-dd", "ddMMyyyy", "dd-MM-yyyy"}) {
                SimpleDateFormat sdf = new SimpleDateFormat(fmt);
                String oldDateStr = sdf.format(previousReconDate);
                String newDateStr = sdf.format(newReconDate);
                if (previousTag.contains(oldDateStr)) {
                    return previousTag.replace(oldDateStr, newDateStr);
                }
            }

            log.warn("Could not find any date pattern in tag={} to replace. Returning original tag.", previousTag);
            return previousTag;

        } catch (Exception e) {
            log.error("Error rebuilding tag with new date for tag={}: {}", previousTag, e.getMessage());
            return previousTag;
        }
    }

    private List<GLBalance> resolveMissingBranchBalances(List<GLBalance> extractedBranchBalances, GlMaintenance gl, SourceType sourceType, Date reconDate, ModuleType moduleType, ModuleSession session) {

        Set<String> transactedTodayKeys = extractedBranchBalances.stream()
                .filter(b -> b.getBranch() != null && b.getCurrency() != null)
                .map(b -> b.getBranch().getId() + "-" + b.getCurrency().getId())
                .collect(Collectors.toSet());

        Set<Long> linkedCurrencyIds = gl.getCurrencies() != null
                ? gl.getCurrencies().stream()
                .map(Currency::getId)
                .collect(Collectors.toSet())
                : Collections.emptySet();

        List<GLBalance> mostRecentPerCombination = gLBalanceRepository.findMostRecentBalancePerBranchCurrencyBeforeDate(gl.getId(), sourceType, reconDate);

        if (mostRecentPerCombination.isEmpty()) {
            log.info("BRANCH carry-forward: no historical balances found for GL={} sourceType={} before {}. Nothing to carry forward.",
                    gl.getGlName(), sourceType, reconDate);
            return Collections.emptyList();
        }

        List<GLBalance> carried = new ArrayList<>(mostRecentPerCombination.size());

        for (GLBalance prev : mostRecentPerCombination) {
            ReconBranches prevBranch = prev.getBranch();
            Currency currency = prev.getCurrency();

            if (prevBranch == null || currency == null) {
                log.warn("BRANCH carry-forward: skipping record id={} — branch or currency is null.", prev.getId());
                continue;
            }
            Long currencyId = currency.getId();
            String key = prevBranch.getId() + "-" + currencyId;
            if (!linkedCurrencyIds.contains(currencyId)) {
                log.debug("BRANCH carry-forward: skipping branch={} currency={} — " +
                                "currency no longer linked to GL={}.",
                        prevBranch.getBranchCode(), currency.getCurrencyName(), gl.getGlName());
                continue;
            }

            if (transactedTodayKeys.contains(key)) {
                continue;
            }

            Double prevClosing = prev.getClosingBalance();


            carried.add(GLBalance.builder()
                    .glAccount(prev.getGlAccount())
                    .glMaintenance(gl)
                    .moduleType(moduleType)
                    .session(session)
                    .reconDate(reconDate)
                    .sourceType(sourceType)
                    .branch(prevBranch)
                    .tag(prev.getTag())
                    .currency(currency)
                    .fileType(prev.getFileType())
                    .openingBalance(prevClosing)
                    .closingBalance(prevClosing)
                    .build());
        }

        log.info("BRANCH carry-forward: GL={} sourceType={} — carried forward {} balance(s) for date={}.",
                gl.getGlName(), sourceType, carried.size(), reconDate);

        return carried;
    }



}
