package co.ke.emtechhousee.emtr.ReconEngine.services;

import co.ke.emtechhousee.emtr.ReconEngine.dtos.TransactionSplitResult;
import co.ke.emtechhousee.emtr.ReconEngine.enums.SourceType;
import co.ke.emtechhousee.emtr.ReconEngine.helperClasses.ReconHelperMethods;
import co.ke.emtechhousee.emtr.ReconEngine.helperClasses.ReconciliationResult;
import co.ke.emtechhousee.emtr.ReconEngine.mock.MockService;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.TransactionsRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.models.MatchingConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.repository.MatchingConfigRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.MatchingRuleConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.Operator;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.TransactionPairIdentifier;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.Service.ReconStatusService;
import co.ke.emtechhousee.emtr.Utils.CONSTANTS;
import co.ke.emtechhousee.emtr.Utils.EntityResponse;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig.ReconTypeFileInfo;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.TransactionRecord;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.components.TransactionFilePreview;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.ReconMgt;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.ReconMgtRepo;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.ReconMgtService;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.data.util.Pair;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoField;
import java.time.temporal.TemporalAccessor;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class Reconciler {
    private final ReconLockRegistry lockRegistry;
    private final ReconMgtRepo reconMgtRepo;
    private final ModuleTypeRepo moduleTypeRepo;
    private final GlMaintenanceRepository glMaintenanceRepository;
    private final  MatchingConfigRepository matchingConfigRepository;
    private final MockService mockService;
    private final ReconHelperMethods reconHelperMethods;
    private final ReconMgtService reconMgtService;
    private final TransactionsRepository transactionRepository;
    private final TransactionFilePreview transactionFilePreview;
    private final ReconStatusService reconStatusService;
    private final int batchSize = 10000;

    @PersistenceContext
    private EntityManager entityManager;

    @Transactional
    public ResponseEntity<EntityResponse<?>> executeReconciliation(Long moduleTypeId, Date reconDate) {

        log.info("Starting reconciliation for ModuleType: {} on Date: {}", moduleTypeId, reconDate);

        EntityResponse<Object> response = new EntityResponse<>();
        response.setReconDate(reconDate);

        long lockKey = ReconHelperMethods.buildLockKey(moduleTypeId);
        long executionStartTime = System.currentTimeMillis();

        if (!lockRegistry.tryAcquire(lockKey)) {
            response.setMessage("Reconciliation already running for this module");
            response.setStatusCode(409);
            response.setReconStatus(false);
            return ResponseEntity.status(409).body(response);
        }

        boolean reconciliationSuccess = false;
        boolean hasUnreconciledGl = false;
        List<GlMaintenance> validatedGls = new ArrayList<>();
        List<Transactions> coreForRecon = new ArrayList<>();
        List<Transactions> tpForRecon = new ArrayList<>();

        try {

            ModuleType moduleType = moduleTypeRepo.findById(moduleTypeId).orElseThrow(() -> new ResourceNotFoundException("Module Type not found"));
            List<GlMaintenance> gls = glMaintenanceRepository.findActiveReconciliationGlsManagedUnderModuleType(moduleTypeId);

            if (gls.isEmpty()) {
                response.setMessage("No GLs configured for reconciliation");
                response.setStatusCode(204);
                response.setReconStatus(false);
                return ResponseEntity.ok(response);
            }

            MatchingConfig matchingConfig = matchingConfigRepository.findById(moduleTypeId).orElse(null);

            if (matchingConfig == null) {
                response.setMessage("No matching rules configured for this module");
                response.setStatusCode(204);
                response.setReconStatus(false);
                return ResponseEntity.ok(response);
            }

            List<Transactions> coreTransactions = new ArrayList<>();
            List<Transactions> thirdPartyTransactions = new ArrayList<>();

            for (GlMaintenance gl : gls) {

                Optional<ReconMgt> existingRecon =
                        reconMgtRepo.findByGlMaintenanceAndReconDate(gl, reconDate);

                if (existingRecon.isPresent()
                        && Boolean.TRUE.equals(existingRecon.get().getStatus())) {
                    continue;
                }

                hasUnreconciledGl = true;

                GlMaintenance validated = validateAndLoadGl(gl.getId(), moduleType);
                if (validated != null) {
                    validatedGls.add(validated);
                }

                Pair<ReconTypeFileInfo, List<TransactionRecord>> coreFile =
                        transactionFilePreview.processReconciliationFile(String.valueOf(SourceType.SOURCE), gl.getId(), dateToString(reconDate));

                Pair<ReconTypeFileInfo, List<TransactionRecord>> tpFile =
                        transactionFilePreview.processReconciliationFile(String.valueOf(SourceType.DESTINATION), gl.getId(), dateToString(reconDate));

                coreTransactions.addAll(
                        coreFile.getSecond()
                                .stream()
                                .map(r -> mapToTransaction(r, gl, SourceType.SOURCE, reconDate))
                                .toList()
                );

                thirdPartyTransactions.addAll(
                        tpFile.getSecond()
                                .stream()
                                .map(r -> mapToTransaction(r, gl, SourceType.DESTINATION, reconDate))
                                .toList()
                );
            }

            if (!hasUnreconciledGl) {
                response.setMessage("All GLs under this module have already been reconciled");
                response.setStatusCode(200);
                response.setReconStatus(true);
                return ResponseEntity.ok(response);
            }

            TransactionSplitResult coreSplit = splitDuplicates(coreTransactions);
            TransactionSplitResult tpSplit = splitDuplicates(thirdPartyTransactions);

            coreForRecon.addAll(reconHelperMethods.getOutstandingTransactions(moduleTypeId, reconDate, SourceType.SOURCE));
            coreForRecon.addAll(coreSplit.getUnique());

            tpForRecon.addAll(reconHelperMethods.getOutstandingTransactions(moduleTypeId, reconDate, SourceType.DESTINATION));
            tpForRecon.addAll(tpSplit.getUnique());

            log.info("Recon input Core: {}, TP: {}", coreForRecon.size(), tpForRecon.size());

            reconcileTransactions(coreForRecon, tpForRecon, matchingConfig);

            // classify records that have not been matched
            reconStatusService.classifyRecords(coreForRecon, tpForRecon, moduleTypeId);

            // any record still not classified after reconStatusService processing is marked as EXCEPTION
            coreForRecon.stream().filter(tx -> tx.getStatus() == null).forEach(tx -> tx.setStatus(CONSTANTS.EXCEPTION));

            tpForRecon.stream().filter(tx -> tx.getStatus() == null).forEach(tx -> tx.setStatus(CONSTANTS.EXCEPTION));


            saveInBatchesEntityManager(coreForRecon, batchSize);
            saveInBatchesEntityManager(tpForRecon, batchSize);

            reconciliationSuccess = true;

            response.setMessage("Reconciliation completed successfully");
            response.setStatusCode(200);
            response.setReconStatus(true);

            return ResponseEntity.ok(response);

        } catch (Exception e) {
            log.error("Error during reconciliation", e);
            response.setMessage("Error during reconciliation: " + e.getMessage());
            response.setStatusCode(500);
            response.setReconStatus(false);

            return ResponseEntity.status(500).body(response);

        } finally {
            long executionDuration = System.currentTimeMillis() - executionStartTime;
            String executedAt = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date());
            for (GlMaintenance gl : validatedGls) {
                ReconciliationResult result = buildReconciliationResult(gl, moduleTypeId, reconDate, executedAt, coreForRecon,tpForRecon, reconciliationSuccess, validatedGls.size());
                reconMgtService.saveExecutionDetails(gl, reconDate, executionDuration, result);
            }
            lockRegistry.release(lockKey);
        }
    }

    public static String dateToString(Date date) {
        if (date == null) return null;

        return date.toInstant()
                .atZone(ZoneId.systemDefault())
                .format(DateTimeFormatter.ofPattern("yyyy-MM-dd"));
    }


    private Transactions mapToTransaction(
            TransactionRecord r,
            GlMaintenance gl,
            SourceType source,
            Date reconDate) {

        Transactions tx = new Transactions();
        tx.setRrn(r.getRrn());
        tx.setTranId(r.getTranId());
        tx.setTranType(r.getTranType());
        tx.setTranDate(r.getTranDate() != null ? parseDateSafe(r.getTranDate()) : null);
        tx.setValueDate(r.getValueDate() != null ? parseDateSafe(r.getValueDate()) : null);
        tx.setReconDate(reconDate);
        tx.setTranAmount(r.getTranAmount());
        tx.setTranRemarks(r.getTranRemarks());
        tx.setTranParticular(r.getTranParticular());
        tx.setDescription(r.getTranRemarks());
        tx.setGlMaintenance(gl);
        tx.setSource(source);
        tx.setCustomerAccount(r.getAccount());
        tx.setStatementAccount(r.getAccount());
        tx.setColumnA(r.getColumnA());
        tx.setColumnB(r.getColumnB());
        tx.setColumnC(r.getColumnC());
        tx.setColumnD(r.getColumnD());
        tx.setColumnE(r.getColumnE());
        tx.setColumnF(r.getColumnF());
        tx.setColumnG(r.getColumnG());
        tx.setColumnH(r.getColumnH());
        tx.setColumnI(r.getColumnI());
        tx.setColumnJ(r.getColumnJ());
        tx.setColumnK(r.getColumnK());
        tx.setColumnL(r.getColumnL());
        tx.setColumnM(r.getColumnM());
        tx.setColumnN(r.getColumnN());
        tx.setColumnO(r.getColumnO());
        tx.setColumnP(r.getColumnP());
        tx.setColumnQ(r.getColumnQ());
        tx.setColumnR(r.getColumnR());
        tx.setColumnS(r.getColumnS());
        tx.setColumnT(r.getColumnT());
        tx.setColumnU(r.getColumnU());
        tx.setColumnV(r.getColumnV());
        tx.setColumnW(r.getColumnW());
        tx.setColumnX(r.getColumnX());
        tx.setColumnY(r.getColumnY());
        tx.setColumnZ(r.getColumnZ());
        tx.setRate(r.getExchangeRate());
        tx.setStatus(null);

        return tx;
    }




    @Transactional
    public void saveInBatchesEntityManager(List<Transactions> entities, int batchSize) {
        for (int i = 0; i < entities.size(); i++) {
            entityManager.persist(entities.get(i));

            if (i > 0 && i % batchSize == 0) {
                entityManager.flush();
                entityManager.clear();
            }
        }

        entityManager.flush();
        entityManager.clear();
    }

    private ReconciliationResult buildReconciliationResult(
            GlMaintenance gl,
            Long moduleTypeId,
            Date reconDate,
            String executedAt,
            List<Transactions> coreItems, List<Transactions> tpItems, boolean success, int glsProcessed) {

        int matchedCore = (int) coreItems.stream().filter(tx -> CONSTANTS.MATCH.equals(tx.getStatus())).count();

        int exceptionCore = (int) coreItems.stream().filter(tx -> CONSTANTS.EXCEPTION.equals(tx.getStatus())).count();

        int denominator = Math.min(coreItems.size(), tpItems.size());

        double matchRate = denominator == 0 ? 0.0 : ((double) matchedCore / denominator) * 100;

        ReconciliationResult result = new ReconciliationResult();
        result.setGlMaintenanceId(gl.getId());
        result.setGlName(gl.getGlName());
        result.setModuleTypeId(moduleTypeId);
        result.setProcessingDate(reconDate);
        result.setExecutedAt(executedAt);
        result.setStatus(success ? "SUCCESS" : "FAILED");
        result.setTotalCoreRecords(coreItems.size());
        result.setTotalThirdPartyRecords(tpItems.size());
        result.setMatchedCount(matchedCore);
        result.setExceptionCount(exceptionCore);
        result.setGlsProcessed(glsProcessed);
        result.setMatchRatePercentage(matchRate);

        return result;
    }



    private void reconcileTransactions(List<Transactions> coreItems, List<Transactions> tpItems, MatchingConfig matchingConfig) {
        List<TransactionPairIdentifier> tpis = matchingConfig.getTransactionPairIdentifiers().stream().filter(TransactionPairIdentifier::getStatus).sorted(Comparator.comparing(TransactionPairIdentifier::getId)).toList();

        List<MatchingRuleConfig> ruleConfigs = matchingConfig.getMatchingRuleConfigs().stream()
                .filter(MatchingRuleConfig::getStatus).sorted(Comparator.comparing(MatchingRuleConfig::getPriority).thenComparing(MatchingRuleConfig::getId))
                .toList();

        List<Transactions> activeCore = new ArrayList<>(coreItems);
        List<Transactions> activeTp   = new ArrayList<>(tpItems);

        for (TransactionPairIdentifier tpi : tpis) {

            matchCoreWithThirdParty(activeCore, activeTp, tpi, ruleConfigs);

            // remove matched records to not be considered in the next tpi loop
            activeCore = activeCore.stream()
                    .filter(t -> t.getStatus() == null)
                    .toList();

            activeTp = activeTp.stream()
                    .filter(t -> t.getStatus() == null)
                    .toList();

            if (activeCore.isEmpty() || activeTp.isEmpty()) {
                break;
            }
        }

        markAsException(activeCore);
        markAsException(activeTp);
    }



    private void markAsException(List<Transactions> transactions) {
        for (Transactions tx : transactions) {
            if (tx.getStatus() == null) {
                tx.setStatus(CONSTANTS.EXCEPTION);
            }
        }
    }


    private void matchCoreWithThirdParty(
            List<Transactions> coreTransactions,
            List<Transactions> thirdPartyTransactions,
            TransactionPairIdentifier tpi,
            List<MatchingRuleConfig> ruleConfigs
    ) {

        String sourceColumn = tpi.getSourceColumn();
        String destColumn   = tpi.getDestinationColumn();
        Operator operator   = tpi.getOperator();

        Map<String, Transactions> tpMap =
                thirdPartyTransactions.stream()
                        .map(t -> new AbstractMap.SimpleEntry<>(
                                getColumnValue(t, destColumn), t
                        ))
                        .filter(e -> e.getKey() != null && !e.getKey().isBlank())
                        .collect(Collectors.toMap(
                                e -> e.getKey().trim().toUpperCase(),
                                Map.Entry::getValue,
                                (existing, replacement) -> existing
                        ));

        for (Transactions coreTx : coreTransactions) {

            if (coreTx.getStatus() != null) continue;

            String sourceValue = getColumnValue(coreTx, sourceColumn);
            if (sourceValue == null || sourceValue.isBlank()) continue;

            if (operator == Operator.EQUALS || operator == Operator.NOT_EQUALS) {

                String key = sourceValue.trim().toUpperCase();
                Transactions tpTx = tpMap.get(key);

                if (tpTx != null &&
                        evaluateOperator(
                                operator,
                                sourceValue,
                                getColumnValue(tpTx, destColumn),
                                null
                        ) &&
                        allRulesMatch(coreTx, tpTx, ruleConfigs)) {

                    coreTx.setStatus(CONSTANTS.MATCH);
                    tpTx.setStatus(CONSTANTS.MATCH);
                }

            } else {

                for (Transactions tpTx : thirdPartyTransactions) {

                    if (tpTx.getStatus() != null) continue;

                    String destValue = getColumnValue(tpTx, destColumn);

                    if (evaluateOperator(operator, sourceValue, destValue, null) &&
                            allRulesMatch(coreTx, tpTx, ruleConfigs)) {

                        coreTx.setStatus(CONSTANTS.MATCH);
                        tpTx.setStatus(CONSTANTS.MATCH);
                        break;
                    }
                }
            }
        }
    }



    private boolean evaluateRule(
            Transactions coreTx,
            Transactions tpTx,
            MatchingRuleConfig rule) {

        String sourceValue = getColumnValue(coreTx, rule.getSourceColumn());
        String destValue   = getColumnValue(tpTx, rule.getDestinationColumn());

        return evaluateOperator(
                rule.getOperator(),
                sourceValue,
                destValue,
                rule.getTolerance()
        );
    }

    private boolean allRulesMatch(
            Transactions coreTx,
            Transactions tpTx,
            List<MatchingRuleConfig> ruleConfigs) {

        for (MatchingRuleConfig rule : ruleConfigs) {
            if (!evaluateRule(coreTx, tpTx, rule)) {
                return false;
            }
        }
        return true;
    }


    private String getColumnValue(Transactions tx, String columnName) {
        try {
            Field field = Transactions.class.getDeclaredField(columnName);
            field.setAccessible(true);

            Object value = field.get(tx);
            return value != null ? value.toString() : null;

        } catch (NoSuchFieldException | IllegalAccessException e) {
            throw new RuntimeException(
                    "Invalid destination column: " + columnName, e
            );
        }
    }


    private BigDecimal convertToBigDecimal(String value) {
        try {
            return value != null ? new BigDecimal(value.trim()) : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }



    private boolean evaluateOperator(
            Operator operator,
            String sourceValue,
            String destValue,
            BigDecimal tolerance
    ) {

        String src = sourceValue != null ? sourceValue.trim() : null;
        String dst = destValue != null ? destValue.trim() : null;


        if (tolerance != null
                && tolerance.compareTo(BigDecimal.ZERO) > 0
                && src != null
                && dst != null) {

            BigDecimal srcNum = convertToBigDecimal(src);
            BigDecimal dstNum = convertToBigDecimal(dst);

            if (srcNum != null && dstNum != null) {
                BigDecimal diff = srcNum.subtract(dstNum).abs();

                return switch (operator) {
                    case EQUALS -> diff.compareTo(tolerance) <= 0;
                    case NOT_EQUALS -> diff.compareTo(tolerance) > 0;
                    default -> false;
                };
            }
        }


        return switch (operator) {

            case EQUALS ->
                    src != null && dst != null && src.equalsIgnoreCase(dst);

            case NOT_EQUALS ->
                    src != null && dst != null && !src.equalsIgnoreCase(dst);

            case CONTAINS ->
                    src != null && dst != null &&
                            src.toUpperCase().contains(dst.toUpperCase());

            case NOT_CONTAINS ->
                    src != null && dst != null &&
                            !src.toUpperCase().contains(dst.toUpperCase());

            case EMPTY ->
                    src == null || src.isBlank();

            case NOT_EMPTY ->
                    src != null && !src.isBlank();

            case MATCH_REGEX ->
                    src != null && dst != null && src.matches(dst);

            case NOT_MATCH_REGEX ->
                    src != null && dst != null && !src.matches(dst);
        };
    }



    private String buildUniqueKey(Transactions tx) {
        return String.join("|",
                tx.getRrn(),
                toStr(tx.getTranAmount()),
                toStr(tx.getDebitAmount()),
                toStr(tx.getCreditAmount()),
                toStr(tx.getFeeAmount()),
                tx.getTranType(),
                tx.getTranId(),
                toStr(tx.getTranDate()),
                toStr(tx.getValueDate()),
                toStr(tx.getReconDate()),
                tx.getTranRemarks(),
                tx.getTranParticular(),
                tx.getStatementAccount(),
                tx.getGlAccount(),
                tx.getCustomerAccount(),
                tx.getPhoneNumber(),
                tx.getCardNumber(),
                tx.getStatus(),
                toStr(tx.getIsVerified()),
                tx.getDescription(),

                // Column A → Z
                toStr(tx.getColumnA()),
                toStr(tx.getColumnB()),
                toStr(tx.getColumnC()),
                toStr(tx.getColumnD()),
                toStr(tx.getColumnE()),
                tx.getColumnF(),
                tx.getColumnG(),
                tx.getColumnH(),
                tx.getColumnI(),
                tx.getColumnJ(),
                tx.getColumnK(),
                tx.getColumnL(),
                tx.getColumnM(),
                tx.getColumnN(),
                toStr(tx.getColumnO()),
                toStr(tx.getColumnP()),
                toStr(tx.getColumnQ()),
                toStr(tx.getColumnR()),
                toStr(tx.getColumnS()),
                toStr(tx.getColumnT()),
                toStr(tx.getColumnU()),
                toStr(tx.getColumnV()),
                tx.getColumnW(),
                tx.getColumnX(),
                tx.getColumnY(),
                tx.getColumnZ()
        );
    }

    private String toStr(Object value) {
        return value == null ? "NULL" : value.toString();
    }

    public TransactionSplitResult splitDuplicates(List<Transactions> transactions) {

        Map<String, Transactions> uniqueMap = new HashMap<>();
        List<Transactions> duplicates = new ArrayList<>();

        for (Transactions tx : transactions) {
            String key = buildUniqueKey(tx);

            if (uniqueMap.containsKey(key)) {
                duplicates.add(tx);
            } else {
                uniqueMap.put(key, tx);
            }
        }

        return new TransactionSplitResult(
                new ArrayList<>(uniqueMap.values()),
                duplicates
        );
    }


    private GlMaintenance validateAndLoadGl(Long glId, ModuleType moduleType) {
        GlMaintenance gl = entityManager.find(GlMaintenance.class, glId);
        if (Boolean.TRUE.equals(moduleType.getGlNumberMatchWithStatementAccount())) {
            if(gl.getGlNumber() == null || gl.getGlNumber().trim().isEmpty() || gl.getStatementAccountNumber() == null || gl.getStatementAccountNumber().trim().isEmpty()) {
                return null;
            }
        }
        return gl;
    }

    private static final List<DateTimeFormatter> DATE_FORMATTERS = List.of(
            DateTimeFormatter.ofPattern("yyyy-MM-dd"),
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"),
            DateTimeFormatter.ofPattern("dd-MM-yyyy"),
            DateTimeFormatter.ofPattern("dd/MM/yyyy"),
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss"),
            DateTimeFormatter.ofPattern("yyyyMMdd"),
            DateTimeFormatter.ofPattern("yyyyMMddHHmmss")
    );

    private Date parseDateSafe(String value) {

        if (value == null || value.isBlank()) {
            return null;
        }

        String cleaned = value.trim();

        for (DateTimeFormatter formatter : DATE_FORMATTERS) {
            try {
                TemporalAccessor parsed = formatter.parse(cleaned);

                if (parsed.isSupported(ChronoField.HOUR_OF_DAY)) {
                    return Date.from(
                            LocalDateTime.from(parsed)
                                    .atZone(ZoneId.systemDefault())
                                    .toInstant()
                    );
                } else {
                    return Date.from(
                            LocalDate.from(parsed)
                                    .atStartOfDay(ZoneId.systemDefault())
                                    .toInstant()
                    );
                }

            } catch (DateTimeParseException ignored) {
            }
        }

        try {
            long epoch = Long.parseLong(cleaned);
            return new Date(epoch);
        } catch (NumberFormatException ignored) {
        }

        log.warn("Unable to parse date value: '{}'", value);
        return null;
    }


}
