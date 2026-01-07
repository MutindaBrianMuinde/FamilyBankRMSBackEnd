//package co.ke.emtechhousee.emtr.ReconEngine.services;
//
//import co.ke.emtechhousee.emtr.Auditing.AuditTrail.AuditTrailProvider;
//import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventStatus;
//import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventType;
//import co.ke.emtechhousee.emtr.ReconEngine.enums.SourceType;
//import co.ke.emtechhousee.emtr.ReconEngine.helperClasses.ReconHelperMethods;
//import co.ke.emtechhousee.emtr.ReconEngine.helperClasses.ReconciliationResult;
//import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
//import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
//import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
//import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.models.MatchingConfig;
//import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.repository.MatchingConfigRepository;
//import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.MatchingRuleConfig;
//import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.Operator;
//import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
//import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
//import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Service.SubsidiaryConfigImpl;
//import co.ke.emtechhousee.emtr.StandardConfigs.pairidentifier.TransactionPairIdentifier;
//import co.ke.emtechhousee.emtr.Utils.ReconMgt.ReconMgt;
//import co.ke.emtechhousee.emtr.Utils.ReconMgt.ReconMgtRepo;
//import co.ke.emtechhousee.emtr.Utils.ReconMgt.ReconMgtService;
//import jakarta.persistence.EntityManager;
//import jakarta.persistence.PersistenceContext;
//import jakarta.transaction.Transactional;
//import lombok.RequiredArgsConstructor;
//import lombok.extern.slf4j.Slf4j;
//import org.springframework.stereotype.Service;
//
//import java.lang.reflect.Field;
//import java.math.BigDecimal;
//import java.text.SimpleDateFormat;
//import java.util.*;
//import java.util.concurrent.atomic.AtomicBoolean;
//import java.util.regex.Matcher;
//import java.util.regex.Pattern;
//import java.util.stream.Collectors;
//
//@Service
//@RequiredArgsConstructor
//@Slf4j
//public class Reconciler {
//    private final ReconLockRegistry lockRegistry;
//    private final MatchingConfigRepository matchingConfigRepository;
//    private final ReconHelperMethods reconHelperMethods;
//    private final ModuleTypeRepo moduleTypeRepo;
//    private final GlMaintenanceRepository glMaintenanceRepository;
//    private final ReconMgtService reconMgtService;
//    private final ReconMgtRepo reconMgtRepo;
//    private final VarianceTracking varianceTracking;
//    private final AuditTrailProvider audit;
//    private final SubsidiaryConfigImpl subsidiaryConfigImpl;
//    @PersistenceContext
//    private EntityManager entityManager;
//
//    @Transactional(rollbackOn = Exception.class)
//    public ReconciliationResult executeReconciliation(Long moduleTypeId, Date reconDate) throws Exception {
//        long executionStartTime = System.currentTimeMillis();
//        ModuleType moduleType = moduleTypeRepo.findById(moduleTypeId).orElseThrow();
//        String lockKey = ReconHelperMethods.buildLockKey(moduleTypeId, reconDate);
//        if (!lockRegistry.tryAcquire(lockKey)) {
//            throw new IllegalStateException("Reconciliation already running for Module " + moduleTypeId + " and date " + reconDate);
//        }
//
//        List<GlMaintenance> validatedGls = null;
//        boolean reconciliationSuccess = false;
//
//        try {
//            log.info("\n");
//            log.info("Reconciliation started for module={}, date={}", moduleTypeId, reconDate);
//            String executionTs = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date());
//            List<GlMaintenance> gls = glMaintenanceRepository.findActiveReconciliationGlsManagedUnderModuleType(moduleTypeId);
//            if (gls.isEmpty()) {
//                return ReconciliationResult.noGlsUnderModule(moduleTypeId, reconDate);
//            }
//            log.info("Found {} GLs under this module: {}", gls.size(), gls.stream().map(GlMaintenance::getGlName).collect(Collectors.toList()));
//
//            Optional<MatchingConfig> rules = matchingConfigRepository.findById(moduleTypeId);
//            if (rules.isEmpty()) {
//                long executionEndTime = System.currentTimeMillis();
//                long executionDuration = executionEndTime - executionStartTime;
//                for (GlMaintenance gl : gls) {
//                    reconMgtService.saveExecutionDetails(gl, reconDate, executionDuration, false, "No rules configured", gl.getReconType());
//                }
//                return ReconciliationResult.noRulesConfigured(moduleTypeId, reconDate, executionTs);
//            }
//            log.info("Found {} GLs and {} rules for module", gls.size(), rules.size());
//            validatedGls = new ArrayList<>();
//            for (GlMaintenance gl : gls) {
//                Optional<ReconMgt> existingRecon = reconMgtRepo.findByGlMaintenanceAndReconDate(gl, reconDate);
//                if (existingRecon.isPresent() && Boolean.TRUE.equals(existingRecon.get().getStatus())) {
//                    return ReconciliationResult.alreadyReconciled(gl, reconDate, "Reconciliation for GL " + gl.getGlName() + " has already been done for date " + reconDate);
//                }
//
//                GlMaintenance validatedGl = validateAndLoadGl(gl.getId(), moduleType);
//                if (validatedGl == null) {
//                    long executionEndTime = System.currentTimeMillis();
//                    long executionDuration = executionEndTime - executionStartTime;
//                    reconMgtService.saveExecutionDetails(gl, reconDate, executionDuration, false, "GL not eligible", gl.getReconType());
//                    return ReconciliationResult.glNotEligible(gl.getId(), reconDate);
//                }
//                validatedGls.add(validatedGl);
//            }
//            List<Transactions> allCoreRecords = new ArrayList<>();
//            List<Transactions> allThirdPartyRecords = new ArrayList<>();
//            Map<Integer, GlMaintenance> coreGlMap = new HashMap<>();
//            Map<Integer, GlMaintenance> thirdPartyGlMap = new HashMap<>();
//
//            boolean isCoreCombined = Boolean.TRUE.equals(moduleType.getIsCoreCombinedFiles());
//            boolean isThirdPartyCombined = Boolean.TRUE.equals(moduleType.getIsThirdPartyCombinedFiles());
//            reconHelperMethods.getRecords(validatedGls, reconDate, allCoreRecords, allThirdPartyRecords, coreGlMap, thirdPartyGlMap, isCoreCombined, isThirdPartyCombined, moduleTypeId);
//            if (allCoreRecords.isEmpty() && allThirdPartyRecords.isEmpty()) {
//                reconciliationSuccess = true;
//                long executionEndTime = System.currentTimeMillis();
//                long executionDuration = executionEndTime - executionStartTime;
//                for (GlMaintenance gl : validatedGls) {
//                    reconMgtService.saveExecutionDetails(gl, reconDate, executionDuration, true, "No data found", gl.getReconType());
//                }
//                return ReconciliationResult.noDataFound(moduleTypeId, reconDate);
//            }
//            log.info("Total data - Core: {}, ThirdParty: {}", allCoreRecords.size(), allThirdPartyRecords.size());
//
//            try {
//                ReconciliationResult result = reconcileTransactions(allCoreRecords, allThirdPartyRecords, reconDate, moduleType, validatedGls);
//                reconciliationSuccess = true;
//                return result;
//            } catch (Exception e) {
//                reconciliationSuccess = false;
//                audit.log("Recon Engine ", AuditEventType.CREATE, AuditEventStatus.FAILED, Map.of("Initiating reconciliation date " + reconDate + " For Module", moduleType.getModuleName()), "Initiated by: " + subsidiaryConfigImpl.getFullNameOrEmail());
//                return ReconciliationResult.glReconciliationFailed(validatedGls.get(0), reconDate, "Engine failed... " /*+ e.getMessage()*/);
//            }
//        } finally {
//            long executionEndTime = System.currentTimeMillis();
//            long executionDuration = executionEndTime - executionStartTime;
//            if (reconDate != null && validatedGls != null && !validatedGls.isEmpty()) {
//                for (GlMaintenance gl : validatedGls) {
//                    reconMgtService.saveExecutionDetails(gl, reconDate, executionDuration, reconciliationSuccess, reconciliationSuccess ? "Success" : "Failed", gl.getReconType());
//                }
//            }
//            varianceTracking.cleanUp();
//            lockRegistry.release(lockKey);
//        }
//
//    }
//
//    public ReconciliationResult reconcileTransactions(List<Transactions> coreTransactions, List<Transactions> thirdPartyTransactions, Date processingDate, ModuleType moduleType, List<GlMaintenance> validatedGls) {
//
//        for (GlMaintenance gl : validatedGls){
//            varianceTracking.trackPerGl(gl);
//        }
//        //sort unique against duplicates for both core and tp
//        List<Transactions> coreDuplicates = new ArrayList<>();
//        Map<String, Transactions> uniqueCoreTransactions = new HashMap<>();
//
//        List<Transactions> thirdPartyDuplicates = new ArrayList<>();
//        Map<String, Transactions> uniqueThirdPartyTransactions = new HashMap<>();
//
//        MatchingConfig matchingConfig = matchingConfigRepository.findById(moduleType.getId())
//                .orElseThrow(() -> new RuntimeException("No matching rule configured for " + moduleType.getModuleName()));
//
//        List<TransactionPairIdentifier> transactionPairIdentifiers = matchingConfig.getTransactionPairIdentifiers().stream()
//                .filter(TransactionPairIdentifier::getStatus)
//                .collect(Collectors.toList());
//
//        List<MatchingRuleConfig> matchingRuleConfigs = matchingConfig.getMatchingRuleConfigs().stream()
//                .filter(MatchingRuleConfig::getStatus)
//                .sorted(Comparator.comparingInt(MatchingRuleConfig::getPriority))
//                .collect(Collectors.toList());
//
//        for (TransactionPairIdentifier tpi : transactionPairIdentifiers) {
//            Map<String, Transactions> coreSeen = new HashMap<>();
//            Iterator<Transactions> coreIter = coreTransactions.iterator();
//            while (coreIter.hasNext()) {
//                Transactions tx = coreIter.next();
//                Object val = getFieldValue(tx, tpi.getSourceColumn());
//                if (val == null) continue;
//                String key = val.toString().toUpperCase().trim();
//
//                if (coreSeen.containsKey(key)) {
//                    Transactions existing = coreSeen.get(key);
//                    coreDuplicates.add(existing);
//                    coreDuplicates.add(tx);
//                    uniqueCoreTransactions.remove(existing.getRrn());
//                    coreIter.remove();
//                } else {
//                    coreSeen.put(key, tx);
//                    uniqueCoreTransactions.put(tx.getRrn(), tx);
//                }
//            }
//
//            Map<String, Transactions> tpSeen = new HashMap<>();
//            Iterator<Transactions> tpIter = thirdPartyTransactions.iterator();
//            while (tpIter.hasNext()) {
//                Transactions tx = tpIter.next();
//                Object val = getFieldValue(tx, tpi.getDestinationColumn());
//                if (val == null) continue;
//                String key = val.toString().toUpperCase().trim();
//
//                if (tpSeen.containsKey(key)) {
//                    Transactions existing = tpSeen.get(key);
//                    thirdPartyDuplicates.add(existing);
//                    thirdPartyDuplicates.add(tx);
//                    uniqueThirdPartyTransactions.remove(existing.getRrn());
//                    tpIter.remove();
//                } else {
//                    tpSeen.put(key, tx);
//                    uniqueThirdPartyTransactions.put(tx.getRrn(), tx);
//                }
//            }
//        }
//
//
//        //0. Match spillovers against new transactions data.
//
//
//        //1. Match unique transactions
//        List<Transactions> pairedTransactions = new ArrayList<>();
//
//
//        Iterator<Transactions> coreIterator = uniqueCoreTransactions.values().iterator();
//        while (coreIterator.hasNext()) {
//            Transactions coreTxn = coreIterator.next();
//            AtomicBoolean isPaired = new AtomicBoolean(false);
//
//            Optional<Transactions> matchedThirdparty = findPairer(coreTxn, uniqueThirdPartyTransactions, transactionPairIdentifiers);
//
//            if (matchedThirdparty.isPresent()) {
//                Transactions thirdPartyTxn = matchedThirdparty.get();
//
//                boolean isMatch = applyRules(coreTxn, thirdPartyTxn, matchingRuleConfigs);
//
//                if(isMatch) {
//                    pairedTransactions.add(coreTxn);
//                    pairedTransactions.add(thirdPartyTxn);
//                    uniqueThirdPartyTransactions.remove(thirdPartyTxn.getRrn());
//                    isPaired.set(true);
//                }
//            }
//
//            if (!isPaired.get()) {
//                //Pass to exceptions classifier.
//                // thirdPartyTxn.setStatus("Unmatched");
//            }
//        }
//
//        //Handle unmatched unique core and thirdparty later
//        List<Transactions> unmatchedCoreTransactions = new ArrayList<>(uniqueCoreTransactions.values());
//        List<Transactions> unmatchedThirdPartyTransactions = new ArrayList<>(uniqueThirdPartyTransactions.values());
//
//        return ReconciliationResult.moduleSuccess(moduleType.getId(), processingDate);
//
//
//    }
//
//    private boolean applyOperator(Operator operator, Object sourceColumnValue, Object destinationColumnValue, String value, Integer group) {
//        String src = sourceColumnValue != null ? sourceColumnValue.toString() : null;
//        String dst = destinationColumnValue != null ? destinationColumnValue.toString() : null;
//
//        return switch (operator) {
//
//            case EQUALS ->
//                    Objects.equals(src, dst);
//
//            case NOT_EQUALS ->
//                    !Objects.equals(src, dst);
//
//            case CONTAINS ->
//                    containsLogic(src, dst, value, group);
//
//            case NOT_CONTAINS ->
//                    !containsLogic(src, dst, value, group);
//
//            case EMPTY ->
//                    (src == null || src.isBlank()) &&
//                            (dst == null || dst.isBlank());
//
//            case NOT_EMPTY ->
//                    src != null && !src.isBlank() &&
//                            dst != null && !dst.isBlank();
//
//            case MATCH_REGEX ->
//                    regexGroupEquals(src, dst, value, group);
//
//            case NOT_MATCH_REGEX ->
//                    !regexGroupEquals(src, dst, value, group);
//
//            default ->
//                    throw new IllegalArgumentException("Unsupported operator: " + operator);
//        };
//    }
//
//    private boolean containsLogic(String src, String dst, String regex, Integer group) {
//        if (src == null || dst == null) {
//            return false;
//        }
//
//        if (regex == null || regex.isBlank()) {
//            return src.contains(dst) || dst.contains(src);
//        }
//
//        return regexGroupEquals(src, dst, regex, group);
//    }
//
//
//
//
//    private boolean regexGroupEquals(String src, String dst, String regex, Integer group) {
//        if (src == null || dst == null || regex == null || group == null) {
//            return false;
//        }
//
//        Pattern pattern = Pattern.compile(regex);
//
//        Matcher srcMatcher = pattern.matcher(src);
//        Matcher dstMatcher = pattern.matcher(dst);
//
//        if (!srcMatcher.find() || !dstMatcher.find()) {
//            return false;
//        }
//
//        if (group > srcMatcher.groupCount() || group > dstMatcher.groupCount()) {
//            return false;
//        }
//
//        String srcGroup = srcMatcher.group(group);
//        String dstGroup = dstMatcher.group(group);
//
//        return Objects.equals(srcGroup, dstGroup);
//    }
//
//
//    private Optional<Transactions> findPairer(Transactions coreTxn, Map<String, Transactions> uniqueThirdPartyTransactions, List<TransactionPairIdentifier> transactionPairIdentifiers) {
//        for (TransactionPairIdentifier tpi : transactionPairIdentifiers) {
//            Optional<Transactions> matchedThirdParty = uniqueThirdPartyTransactions.values().stream()
//                    .filter(thirdPartyTxn -> {
//                        Object coreValue = getFieldValue(coreTxn, tpi.getSourceColumn());
//                        Object thirdPartyValue = getFieldValue(thirdPartyTxn, tpi.getDestinationColumn());
//                        return applyOperator(tpi.getOperator(), coreValue, thirdPartyValue, tpi.getValue(), tpi.getGroup());
//                    })
//                    .findFirst();
//
//            if(matchedThirdParty.isPresent()) {
//                return matchedThirdParty;
//            }
//        }
//        return Optional.empty();
//    }
//
//    private boolean applyRules(Transactions coreTxn, Transactions thirdPartyTxn, List<MatchingRuleConfig> matchingRuleConfigs) {
//        for (MatchingRuleConfig mrc : matchingRuleConfigs) {
//            Object coreValue = getFieldValue(coreTxn, mrc.getSourceColumn());
//            Object thirdPartyValue = getFieldValue(thirdPartyTxn, mrc.getDestinationColumn());
//
//            boolean operatorPasses = applyOperator(mrc.getOperator(), coreValue, thirdPartyValue, mrc.getValue(), mrc.getGroup());
//
//            if(!operatorPasses) {
//                return false;
//            }
//
//            BigDecimal tolerance = mrc.getTolerance() != null ? mrc.getTolerance() : coreGl.getTolerance();
//            if (!isWithinTolerance(coreTxn, thirdPartyTxn, mrc, tolerance)) {
//                return false;
//            }
//        }
//        return true;
//    }
//
//    private boolean isWithinTolerance(Transactions coreTxn, Transactions thirdPartyTxn, MatchingRuleConfig rule, BigDecimal tolerance) {
//        if (tolerance == null || tolerance.compareTo(BigDecimal.ZERO) <= 0) {
//            return true;
//        }
//        String sourceColumn = rule.getSourceColumn();
//        String destinationColumn = rule.getDestinationColumn();
//
//        if(!reconHelperMethods.isAmountColumn(sourceColumn)) {
//            return true;
//        }
//
//        BigDecimal amount1 = reconHelperMethods.safeBigDecimal(getFieldValue(coreTxn, sourceColumn));
//        BigDecimal amount2 = reconHelperMethods.safeBigDecimal(getFieldValue(thirdPartyTxn, destinationColumn));
//
//        if (amount1 == null || amount2 == null) {
//            return false;
//        }
//        BigDecimal difference = amount1.subtract(amount2).abs();
//        return difference.compareTo(tolerance) <= 0;
//    }
//
//    private Object getFieldValue(Transactions transaction, String fieldName) {
//        try {
//            return switch (fieldName.toLowerCase()) {
//                case "rrn" -> transaction.getRrn();
//                case "tranamount" -> transaction.getTranAmount();
//                case "debitamount" -> transaction.getDebitAmount();
//                case "creditamount" -> transaction.getCreditAmount();
//                case "trantype" -> transaction.getTranType();
//                case "tranid" -> transaction.getTranId();
//                case "trandate" -> transaction.getTranDate();
//                case "valuedate" -> transaction.getValueDate();
//                case "statementaccount" -> transaction.getStatementAccount();
//                case "glaccount" -> transaction.getGlAccount();
//                case "customeraccount" -> transaction.getCustomerAccount();
//                case "phonenumber" -> transaction.getPhoneNumber();
//                case "cardnumber" -> transaction.getCardNumber();
//                case "tranremarks" -> transaction.getTranRemarks();
//                default -> {
//                    if (fieldName.toLowerCase().startsWith("column")) {
//                        yield getDynamicColumnValue(transaction, fieldName);
//                    }
//                    yield null;
//                }
//            };
//        } catch (Exception e) {
//            log.warn("Error accessing field {}: {}", fieldName, e.getMessage());
//            return null;
//        }
//    }
//
//    private Object getDynamicColumnValue(Transactions transaction, String fieldName) {
//        try {
//            Field field = Transactions.class.getDeclaredField(fieldName.toLowerCase());
//            field.setAccessible(true);
//            return field.get(transaction);
//        }  catch (Exception e) {
//            return switch (fieldName.toUpperCase()) {
//                case "COLUMNA" -> transaction.getColumnA();
//                case "COLUMNB" -> transaction.getColumnB();
//                case "COLUMNC" -> transaction.getColumnC();
//                case "COLUMND" -> transaction.getColumnD();
//                case "COLUMNE" -> transaction.getColumnE();
//                case "COLUMNF" -> transaction.getColumnF();
//                case "COLUMNG" -> transaction.getColumnG();
//                case "COLUMNH" -> transaction.getColumnH();
//                case "COLUMNI" -> transaction.getColumnI();
//                case "COLUMNJ" -> transaction.getColumnJ();
//                case "COLUMNK" -> transaction.getColumnK();
//                case "COLUMNL" -> transaction.getColumnL();
//                case "COLUMNM" -> transaction.getColumnM();
//                case "COLUMNN" -> transaction.getColumnN();
//                case "COLUMNO" -> transaction.getColumnO();
//                case "COLUMNP" -> transaction.getColumnP();
//                case "COLUMNQ" -> transaction.getColumnQ();
//                case "COLUMNR" -> transaction.getColumnR();
//                case "COLUMNS" -> transaction.getColumnS();
//                case "COLUMNT" -> transaction.getColumnT();
//                case "COLUMNU" -> transaction.getColumnU();
//                case "COLUMNV" -> transaction.getColumnV();
//                case "COLUMNW" -> transaction.getColumnW();
//                case "COLUMNX" -> transaction.getColumnX();
//                case "COLUMNY" -> transaction.getColumnY();
//                case "COLUMNZ" -> transaction.getColumnZ();
//                default -> null;
//            };
//        }
//    }
//
//    private GlMaintenance validateAndLoadGl(Long glId, ModuleType moduleType) {
//        GlMaintenance gl = entityManager.find(GlMaintenance.class, glId);
//        if (Boolean.TRUE.equals(moduleType.getGlNumberMatchWithStatementAccount())) {
//            if(gl.getGlNumber() == null || gl.getGlNumber().trim().isEmpty() || gl.getStatementAccountNumber() == null || gl.getStatementAccountNumber().trim().isEmpty()) {
//                return null;
//            }
//        }
//        return gl;
//    }
//}
