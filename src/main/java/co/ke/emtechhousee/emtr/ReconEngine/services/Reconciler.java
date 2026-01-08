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
    @PersistenceContext
    private EntityManager entityManager;

    public ReconciliationResult executeReconciliation(Long moduleTypeId, Date reconDate) {

    ModuleType moduleType = moduleTypeRepo.findById(moduleTypeId).orElseThrow(() -> new ResourceNotFoundException("Module Type not found"));
    long lockKey = ReconHelperMethods.buildLockKey(moduleTypeId, reconDate);
    if (!lockRegistry.tryAcquire(lockKey)) {
        throw new IllegalStateException("Reconciliation already running for Module " + moduleTypeId + " and date " + reconDate);
    }
        boolean reconciliationSuccess = false;
        List<GlMaintenance> validGLs = new ArrayList<>();

        try{
            String executionTs = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date());
            log.info("Starting reconciliation for Module Type ID: {} on Date: {}", moduleTypeId, reconDate);

            List<GlMaintenance> gls = glMaintenanceRepository.findActiveReconciliationGlsManagedUnderModuleType(moduleTypeId);
            if (gls.isEmpty()) {
                log.warn("No GLs configured for reconciliation under Module Type ID: {}", moduleTypeId);
                return ReconciliationResult.noGlsUnderModule(moduleTypeId, reconDate);
            }
            Optional<MatchingConfig> matchingRules = matchingConfigRepository.findById(moduleTypeId);
            if (matchingRules.isEmpty()){
                log.info("No matching rule configured for Module Type ID: {}", moduleTypeId);
                return ReconciliationResult.noRulesConfigured(moduleTypeId, reconDate, executionTs);
            }
            validGLs = new ArrayList<>();
            for (GlMaintenance gl: gls){
                Optional<ReconMgt> existingRecon = reconMgtRepo.findByGlMaintenanceAndReconDate(gl, reconDate);
                if (existingRecon.isPresent() && Boolean.TRUE.equals(existingRecon.get().getStatus())){
                    log.info("Skipping GL ID: {} as it has already been reconciled for Date: {}", gl.getId(), reconDate);
                    continue;
                }
                GlMaintenance validatedGls = validateAndLoadGl(gl.getId(), moduleType);
                validGLs.add(validatedGls);
            }
            // Load data for each valid GL and perform reconciliation

            List<Transactions> coreTransactions = mockService.getCoreTips(moduleTypeId, reconDate);
            List<Transactions> thirdPartyTransactions = mockService.getThirdPartyTips(moduleTypeId, reconDate);

            // Separate duplicates from unique transactions
            TransactionSplitResult coreSplit = splitDuplicates(coreTransactions);
            TransactionSplitResult tpSplit = splitDuplicates(thirdPartyTransactions);

            List<Transactions> uniqueCore = coreSplit.getUnique();
            List<Transactions> duplicateCore = coreSplit.getDuplicates();

            List<Transactions> uniqueThirdParty = tpSplit.getUnique();
            List<Transactions> duplicateThirdParty = tpSplit.getDuplicates();

            reconcileTransactions(uniqueCore, uniqueThirdParty, matchingRules.get());


            List<Transactions> outStandingCoreItems = reconHelperMethods.getOutstandingTransactions(moduleTypeId, reconDate, SourceType.SOURCE);
            List<Transactions> outstandingThirdPartyItems = reconHelperMethods.getOutstandingTransactions(moduleTypeId, reconDate, SourceType.DESTINATION);


        }finally {
            lockRegistry.release(Long.valueOf(lockKey));
            log.info("Reconciliation process completed for Module Type ID: {} on Date: {}", moduleTypeId, reconDate);
        }

        return null;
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

        log.info("Total matches across all TPIs: {}", totalMatches.get());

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
