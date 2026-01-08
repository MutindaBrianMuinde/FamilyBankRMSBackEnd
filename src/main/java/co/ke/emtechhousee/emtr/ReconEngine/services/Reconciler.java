package co.ke.emtechhousee.emtr.ReconEngine.services;

import co.ke.emtechhousee.emtr.Auditing.AuditTrail.AuditTrailProvider;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventStatus;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventType;
import co.ke.emtechhousee.emtr.ReconEngine.dtos.TransactionSplitResult;
import co.ke.emtechhousee.emtr.ReconEngine.enums.SourceType;
import co.ke.emtechhousee.emtr.ReconEngine.helperClasses.ReconHelperMethods;
import co.ke.emtechhousee.emtr.ReconEngine.helperClasses.ReconciliationResult;
import co.ke.emtechhousee.emtr.ReconEngine.mock.MockService;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.TransactionsRepository;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.VarianceTrackerRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.models.MatchingConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.repository.MatchingConfigRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.MatchingRuleConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.Operator;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.TransactionPairIdentifier;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Service.SubsidiaryConfigImpl;
import co.ke.emtechhousee.emtr.Utils.CONSTANTS;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.ReconMgt;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.ReconMgtRepo;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.ReconMgtService;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Service;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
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

    @PersistenceContext
    private EntityManager entityManager;

    @Transactional
    public ReconciliationResult executeReconciliation(Long moduleTypeId, Date reconDate) {

        ModuleType moduleType = moduleTypeRepo.findById(moduleTypeId)
                .orElseThrow(() -> new ResourceNotFoundException("Module Type not found"));

        long lockKey = ReconHelperMethods.buildLockKey(moduleTypeId);

        if (!lockRegistry.tryAcquire(lockKey)) {
            throw new IllegalStateException(
                    "Reconciliation already running for Module " + moduleTypeId
            );
        }

        boolean reconciliationSuccess = false;
        List<GlMaintenance> validatedGls = new ArrayList<>();
        long executionStartTime = System.currentTimeMillis();
        List<Transactions> coreForRecon = new ArrayList<>();
        List<Transactions> tpForRecon = new ArrayList<>();
        try {
            String executionTs =
                    new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date());

            log.info(
                    "Starting reconciliation for Module Type ID: {} on Date: {}",
                    moduleTypeId, reconDate
            );

            List<GlMaintenance> gls =
                    glMaintenanceRepository
                            .findActiveReconciliationGlsManagedUnderModuleType(moduleTypeId);

            if (gls.isEmpty()) {
                log.warn("No GLs configured for reconciliation under Module Type ID: {}", moduleTypeId);
                return ReconciliationResult.noGlsUnderModule(moduleTypeId, reconDate);
            }

            Optional<MatchingConfig> matchingRules =
                    matchingConfigRepository.findById(moduleTypeId);

            if (matchingRules.isEmpty()) {
                log.info("No matching rule configured for Module Type ID: {}", moduleTypeId);
                return ReconciliationResult.noRulesConfigured(
                        moduleTypeId, reconDate, executionTs
                );
            }

            List<Transactions> coreTransactions = new ArrayList<>();
            List<Transactions> thirdPartyTransactions = new ArrayList<>();
            for (GlMaintenance gl : gls) {
                Optional<ReconMgt> existingRecon =
                        reconMgtRepo.findByGlMaintenanceAndReconDate(gl, reconDate);

                if (existingRecon.isPresent()
                        && Boolean.TRUE.equals(existingRecon.get().getStatus())) {

                    log.info(
                            "Skipping GL ID: {} as it has already been reconciled for Date: {}",
                            gl.getId(), reconDate
                    );
                    continue;
                }

                GlMaintenance validated = validateAndLoadGl(gl.getId(), moduleType);
                if (validated != null) {
                    validatedGls.add(validated);
                }

                // Load current transactions
                 coreTransactions =
                        mockService.getCoreTips(moduleTypeId, reconDate, gl);

                thirdPartyTransactions =
                        mockService.getThirdPartyTips(moduleTypeId, reconDate, gl);
            }



            // Split duplicates
            TransactionSplitResult coreSplit = splitDuplicates(coreTransactions);
            TransactionSplitResult tpSplit = splitDuplicates(thirdPartyTransactions);

            List<Transactions> uniqueCore = coreSplit.getUnique();
            List<Transactions> uniqueThirdParty = tpSplit.getUnique();

            // Load outstanding (carry-over)
            List<Transactions> outstandingCore =
                    reconHelperMethods.getOutstandingTransactions(
                            moduleTypeId, reconDate, SourceType.SOURCE
                    );

            List<Transactions> outstandingThirdParty =
                    reconHelperMethods.getOutstandingTransactions(
                            moduleTypeId, reconDate, SourceType.DESTINATION
                    );



            coreForRecon.addAll(outstandingCore);
            coreForRecon.addAll(uniqueCore);


            tpForRecon.addAll(outstandingThirdParty);
            tpForRecon.addAll(uniqueThirdParty);

            log.info(
                    "Recon input sizes → Core: {}, TP: {}",
                    coreForRecon.size(),
                    tpForRecon.size()
            );


            reconcileTransactions(
                    coreForRecon,
                    tpForRecon,
                    matchingRules.get()
            );

            coreForRecon.stream()
                    .filter(tx -> tx.getStatus() == null)
                    .forEach(tx -> tx.setStatus(CONSTANTS.EXCEPTION));

            tpForRecon.stream()
                    .filter(tx -> tx.getStatus() == null)
                    .forEach(tx -> tx.setStatus(CONSTANTS.EXCEPTION));

            reconciliationSuccess = true;


            int BATCH_SIZE = 10000;
//
//            saveInBatches(coreForRecon, BATCH_SIZE, transactionRepository);
//            saveInBatches(tpForRecon, BATCH_SIZE, transactionRepository);


        } finally {
            long executionEndTime = System.currentTimeMillis();
            long executionDuration = executionEndTime - executionStartTime;

            String executedAt =
                    new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date());

            for (GlMaintenance gl : validatedGls) {

                ReconciliationResult result = buildReconciliationResult(
                        gl,
                        moduleTypeId,
                        reconDate,
                        executedAt,
                        coreForRecon,
                        tpForRecon,
                        reconciliationSuccess,
                        validatedGls.size()
                );

                reconMgtService.saveExecutionDetails(
                        gl,
                        reconDate,
                        executionDuration,
                        result
                );
            }

            lockRegistry.release(lockKey);
        }

        return ReconciliationResult.reconSuccess(moduleTypeId, reconDate);
    }

    private <T> void saveInBatches(
            List<T> entities,
            int batchSize,
            JpaRepository<T, ?> repository
    ) {
        for (int i = 0; i < entities.size(); i += batchSize) {
            int end = Math.min(i + batchSize, entities.size());
            repository.saveAll(entities.subList(i, end));
            repository.flush();
        }
    }


    private ReconciliationResult buildReconciliationResult(
            GlMaintenance gl,
            Long moduleTypeId,
            Date reconDate,
            String executedAt,
            List<Transactions> coreItems,
            List<Transactions> tpItems,
            boolean success,
            int glsProcessed
    ) {

        int matchedCore = (int) coreItems.stream()
                .filter(tx -> CONSTANTS.MATCH.equals(tx.getStatus()))
                .count();

        int exceptionCore = (int) coreItems.stream()
                .filter(tx -> CONSTANTS.EXCEPTION.equals(tx.getStatus()))
                .count();

        int denominator = Math.min(coreItems.size(), tpItems.size());

        double matchRate = denominator == 0
                ? 0.0
                : ((double) matchedCore / denominator) * 100;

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



    private void reconcileTransactions(
            List<Transactions> coreItems,
            List<Transactions> tpItems,
            MatchingConfig matchingConfig
    ) {

        List<TransactionPairIdentifier> tpis = matchingConfig
                .getTransactionPairIdentifiers()
                .stream()
                .filter(TransactionPairIdentifier::getStatus)
                .sorted(Comparator.comparing(TransactionPairIdentifier::getId))
                .toList();

        List<MatchingRuleConfig> ruleConfigs = matchingConfig
                .getMatchingRuleConfigs()
                .stream()
                .filter(MatchingRuleConfig::getStatus)
                .sorted(Comparator
                        .comparing(MatchingRuleConfig::getPriority)
                        .thenComparing(MatchingRuleConfig::getId))
                .toList();

        AtomicInteger totalMatches = new AtomicInteger();


        for (TransactionPairIdentifier tpi : tpis) {
            totalMatches.addAndGet(
                    matchCoreWithThirdParty(coreItems, tpItems, tpi, ruleConfigs)
            );
        }

        markUnmatchedAsException(coreItems, tpItems);

        log.info("Total matches across all TPIs: {}", totalMatches.get());
    }


    private void markUnmatchedAsException(
            List<Transactions> coreItems,
            List<Transactions> tpItems
    ) {

        int coreExceptions = 0;
        int tpExceptions = 0;

        for (Transactions tx : coreItems) {
            if (tx.getStatus() == null) {
                tx.setStatus(CONSTANTS.EXCEPTION);
                coreExceptions++;
            }
        }

        for (Transactions tx : tpItems) {
            if (tx.getStatus() == null) {
                tx.setStatus(CONSTANTS.EXCEPTION);
                tpExceptions++;
            }
        }

        log.info("Exception marking completed. Core: {}, TP: {}",
                coreExceptions, tpExceptions);
    }


    private int matchCoreWithThirdParty(
            List<Transactions> coreTransactions,
            List<Transactions> thirdPartyTransactions,
            TransactionPairIdentifier tpi,
            List<MatchingRuleConfig> ruleConfigs) {

        String sourceColumn = tpi.getSourceColumn();
        String destColumn   = tpi.getDestinationColumn();
        Operator operator   = tpi.getOperator();

        int matchCount = 0;

        Map<String, Transactions> telcoMap =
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

            boolean matched = false;

            if (operator == Operator.EQUALS || operator == Operator.NOT_EQUALS) {

                String key = sourceValue.trim().toUpperCase();
                Transactions tpTx = telcoMap.get(key);

                if (tpTx != null &&
                        evaluateOperator(operator, sourceValue,
                                getColumnValue(tpTx, destColumn), null)) {

                    //  SECOND LAYER: rule validation
                    if (anyRuleMatches(coreTx, tpTx, ruleConfigs)) {

                        coreTx.setStatus(CONSTANTS.MATCH);
                        tpTx.setStatus(CONSTANTS.MATCH);
                        matchCount++;
                        matched = true;

                        telcoMap.remove(key);
                    }
                }

            } else {

                for (Transactions tpTx : thirdPartyTransactions) {

                    if (tpTx.getStatus() != null) continue;

                    String destValue = getColumnValue(tpTx, destColumn);

                    if (evaluateOperator(operator, sourceValue, destValue, null)) {

                        if (anyRuleMatches(coreTx, tpTx, ruleConfigs)) {

                            coreTx.setStatus(CONSTANTS.MATCH);
                            tpTx.setStatus(CONSTANTS.MATCH);
                            matchCount++;
                            matched = true;
                            break;
                        }
                    }
                }
            }


        }

        return matchCount;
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

    private boolean anyRuleMatches(
            Transactions coreTx,
            Transactions tpTx,
            List<MatchingRuleConfig> ruleConfigs) {

        for (MatchingRuleConfig rule : ruleConfigs) {
            if (evaluateRule(coreTx, tpTx, rule)) {
                return true;
            }
        }
        return false;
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


    private Object resolveColumnValue(Transactions tx, String columnName) {

        return switch (columnName.toLowerCase()) {
            case "rrn" -> tx.getRrn();
            case "tran_id" -> tx.getTranId();
            case "tran_amount" -> tx.getTranAmount();
            case "debit_amount" -> tx.getDebitAmount();
            case "credit_amount" -> tx.getCreditAmount();
            case "tran_type" -> tx.getTranType();
            case "tran_date" -> tx.getTranDate();
            case "value_date" -> tx.getValueDate();
            case "recon_date" -> tx.getReconDate();
            case "customer_account" -> tx.getCustomerAccount();
            case "statement_account" -> tx.getStatementAccount();
            case "phone_number" -> tx.getPhoneNumber();
            case "card_number" -> tx.getCardNumber();

            // Column A → Z
            case "columna" -> tx.getColumnA();
            case "columnb" -> tx.getColumnB();
            case "columnc" -> tx.getColumnC();
            case "columnd" -> tx.getColumnD();
            case "columne" -> tx.getColumnE();
            case "columnf" -> tx.getColumnF();
            case "columng" -> tx.getColumnG();
            case "columnh" -> tx.getColumnH();
            case "columni" -> tx.getColumnI();
            case "columnj" -> tx.getColumnJ();
            case "columnk" -> tx.getColumnK();
            case "columnl" -> tx.getColumnL();
            case "columnm" -> tx.getColumnM();
            case "columnn" -> tx.getColumnN();
            case "columno" -> tx.getColumnO();
            case "columnp" -> tx.getColumnP();
            case "columnq" -> tx.getColumnQ();
            case "columnr" -> tx.getColumnR();
            case "columns" -> tx.getColumnS();
            case "columnt" -> tx.getColumnT();
            case "columnu" -> tx.getColumnU();
            case "columnv" -> tx.getColumnV();
            case "columnw" -> tx.getColumnW();
            case "columnx" -> tx.getColumnX();
            case "columny" -> tx.getColumnY();
            case "columnz" -> tx.getColumnZ();

            default -> null;
        };
    }

}
