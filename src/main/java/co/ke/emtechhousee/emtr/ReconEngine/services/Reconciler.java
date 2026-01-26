//package co.ke.emtechhousee.emtr.ReconEngine.services;
//
//import co.ke.emtechhousee.emtr.ReconEngine.dtos.TransactionSplitResult;
//import co.ke.emtechhousee.emtr.ReconEngine.helperClasses.ReconHelperMethods;
//import co.ke.emtechhousee.emtr.ReconEngine.helperClasses.ReconciliationResult;
//import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
//import co.ke.emtechhousee.emtr.ReconEngine.repositories.TransactionsRepository;
//import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
//import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
//import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.models.MatchingConfig;
//import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.repository.MatchingConfigRepository;
//import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.MatchingRuleConfig;
//import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.Operator;
//import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.TransactionPairIdentifier;
//import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
//import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
//import co.ke.emtechhousee.emtr.Utils.CONSTANTS;
//import co.ke.emtechhousee.emtr.Utils.EntityResponse;
//import co.ke.emtechhousee.emtr.Utils.ReconMgt.ReconMgt;
//import co.ke.emtechhousee.emtr.Utils.ReconMgt.ReconMgtRepo;
//import co.ke.emtechhousee.emtr.Utils.ReconMgt.ReconMgtService;
//import co.ke.emtechhousee.emtr.Utils.ReconMgt.ReconMgtStatus;
//import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
//import jakarta.persistence.EntityManager;
//import jakarta.persistence.PersistenceContext;
//import jakarta.transaction.Transactional;
//import lombok.RequiredArgsConstructor;
//import lombok.extern.slf4j.Slf4j;
//import org.springframework.http.ResponseEntity;
//import org.springframework.stereotype.Service;
//
//import java.lang.reflect.Field;
//import java.math.BigDecimal;
//import java.text.SimpleDateFormat;
//import java.time.Instant;
//import java.util.*;
//import java.util.stream.Collectors;
//
//@Service
//@RequiredArgsConstructor
//@Slf4j
//public class Reconciler {
//    private final ReconLockRegistry lockRegistry;
//    private final ReconMgtRepo reconMgtRepo;
//    private final ModuleTypeRepo moduleTypeRepo;
//    private final GlMaintenanceRepository glMaintenanceRepository;
//    private final  MatchingConfigRepository matchingConfigRepository;
//
//    private final ReconHelperMethods reconHelperMethods;
//    private final ReconMgtService reconMgtService;
//    private final TransactionsRepository transactionRepository;
//    @PersistenceContext
//    private EntityManager entityManager;
//
//    @Transactional
//    public ResponseEntity<EntityResponse<?>> executeReconciliation(Long moduleTypeId, String reconDateStr) {
//        Date reconDate;
//        try {
//            reconDate = new SimpleDateFormat("yyyy-MM-dd").parse(reconDateStr);
//        } catch (Exception e) {
//            EntityResponse<Object> response = new EntityResponse<>();
//            response.setMessage("Invalid date format. Please use 'yyyy-MM-dd'.");
//            response.setStatusCode(400);
//            response.setReconStatus(false);
//            return ResponseEntity.badRequest().body(response);
//        }
//
//        log.info("Starting reconciliation for ModuleType: {} on Date: {}", moduleTypeId, reconDate);
//        ModuleType moduleType = moduleTypeRepo.findById(moduleTypeId).orElseThrow(() -> new ResourceNotFoundException("Module Type not found"));
//
//        EntityResponse<Object> response = new EntityResponse<>();
//        response.setReconDate(reconDate);
//
//        long lockKey = ReconHelperMethods.buildLockKey(moduleTypeId);
//        Instant executionStartTime = Instant.now();
//
//        if (!lockRegistry.tryAcquire(lockKey)) {
//            response.setMessage("Reconciliation already running for this module");
//            response.setStatusCode(409);
//            response.setReconStatus(false);
//            return ResponseEntity.status(409).body(response);
//        }
//        boolean reconciliationSuccess = false;
//        List<GlMaintenance> validatedGls = new ArrayList<>();
//
//        try {
//
//
//            List<GlMaintenance> gls = glMaintenanceRepository.findActiveReconciliationGlsManagedUnderModuleType(moduleTypeId);
//
//            if (gls.isEmpty()) {
//                response.setMessage("No GLs configured for reconciliation");
//                response.setStatusCode(204);
//                response.setReconStatus(false);
//                return ResponseEntity.ok(response);
//            }
//
//            MatchingConfig matchingConfig = matchingConfigRepository.findById(moduleTypeId).orElse(null);
//
//            if (matchingConfig == null) {
//                response.setMessage("No matching rules configured for this module");
//                response.setStatusCode(204);
//                response.setReconStatus(false);
//                return ResponseEntity.ok(response);
//            }
//
//            List<Transactions> coreTransactions = new ArrayList<>();
//            List<Transactions> thirdPartyTransactions = new ArrayList<>();
//
//            for (GlMaintenance gl : gls) {
//
//
//                GlMaintenance validated = validateAndLoadGl(gl.getId(), moduleType);
//                if (validated != null) {
//                    validatedGls.add(validated);
//                }
//
//            }
//            boolean isCoreCombined = Boolean.TRUE.equals(moduleType.getIsCoreCombinedFiles());
//            boolean isThirdPartyCombined = Boolean.TRUE.equals(moduleType.getIsThirdPartyCombinedFiles());
//            reconHelperMethods.getRecords(validatedGls, reconDateStr, reconDate, coreTransactions, thirdPartyTransactions,isCoreCombined, isThirdPartyCombined, moduleType);
//
//            TransactionSplitResult coreSplit = splitDuplicates(coreTransactions);
//            TransactionSplitResult tpSplit = splitDuplicates(thirdPartyTransactions);
//
//
//            List<Transactions> coreForRecon = new ArrayList<>(coreSplit.getUnique());
//
//            List<Transactions> tpForRecon = new ArrayList<>(tpSplit.getUnique());
//
//            log.info("Recon input Core: {}, TP: {}", coreForRecon.size(), tpForRecon.size());
//
//            reconcileTransactions(coreForRecon, tpForRecon, matchingConfig);
//
//            coreForRecon.stream().filter(tx -> tx.getStatus() == null).forEach(tx -> tx.setStatus(CONSTANTS.EXCEPTION));
//
//            tpForRecon.stream().filter(tx -> tx.getStatus() == null).forEach(tx -> tx.setStatus(CONSTANTS.EXCEPTION));
//
//
//            saveInBatchesEntityManager(coreForRecon, 10000);
//            saveInBatchesEntityManager(tpForRecon, 10000);
//
//            reconciliationSuccess = true;
//
//            response.setMessage("Reconciliation completed successfully");
//            response.setStatusCode(200);
//            response.setReconStatus(true);
//
//            return ResponseEntity.ok(response);
//
//        } catch (Exception e) {
//            log.error("Error during reconciliation", e);
//            response.setMessage("Error during reconciliation: " + e.getMessage());
//            response.setStatusCode(500);
//            response.setReconStatus(false);
//
//            return ResponseEntity.status(500).body(response);
//
//        } finally {
//            reconMgtService.saveReconMgtDetails(moduleType, reconDate, executionStartTime, Instant.now(), ReconMgtStatus.COMPLETED);
//            lockRegistry.release(lockKey);
//        }
//    }
//
//
//    @Transactional
//    public void saveInBatchesEntityManager(List<Transactions> entities, int batchSize) {
//        for (int i = 0; i < entities.size(); i++) {
//            entityManager.persist(entities.get(i));
//
//            if (i > 0 && i % batchSize == 0) {
//                entityManager.flush();
//                entityManager.clear();
//            }
//        }
//
//        entityManager.flush();
//        entityManager.clear();
//    }
//
//
//    private void reconcileTransactions(List<Transactions> coreItems, List<Transactions> tpItems, MatchingConfig matchingConfig) {
//        List<TransactionPairIdentifier> tpis = matchingConfig.getTransactionPairIdentifiers().stream().filter(TransactionPairIdentifier::getStatus).sorted(Comparator.comparing(TransactionPairIdentifier::getId)).toList();
//
//        List<MatchingRuleConfig> ruleConfigs = matchingConfig.getMatchingRuleConfigs().stream()
//                .filter(MatchingRuleConfig::getStatus).sorted(Comparator.comparing(MatchingRuleConfig::getPriority).thenComparing(MatchingRuleConfig::getId))
//                .toList();
//
//        List<Transactions> activeCore = new ArrayList<>(coreItems);
//        List<Transactions> activeTp   = new ArrayList<>(tpItems);
//
//        for (TransactionPairIdentifier tpi : tpis) {
//
//            matchCoreWithThirdParty(activeCore, activeTp, tpi, ruleConfigs);
//
//            activeCore = activeCore.stream()
//                    .filter(t -> t.getStatus() == null)
//                    .toList();
//
//            activeTp = activeTp.stream()
//                    .filter(t -> t.getStatus() == null)
//                    .toList();
//
//            if (activeCore.isEmpty() || activeTp.isEmpty()) {
//                break;
//            }
//        }
//
//        markAsException(activeCore);
//        markAsException(activeTp);
//    }
//
//
//
//    private void markAsException(List<Transactions> transactions) {
//        for (Transactions tx : transactions) {
//            if (tx.getStatus() == null) {
//                tx.setStatus(CONSTANTS.EXCEPTION);
//            }
//        }
//    }
//
//
//    private void matchCoreWithThirdParty(
//            List<Transactions> coreTransactions,
//            List<Transactions> thirdPartyTransactions,
//            TransactionPairIdentifier tpi,
//            List<MatchingRuleConfig> ruleConfigs
//    ) {
//
//        String sourceColumn = tpi.getSourceColumn();
//        String destColumn   = tpi.getDestinationColumn();
//        Operator operator   = tpi.getOperator();
//
//        Map<String, Transactions> tpMap =
//                thirdPartyTransactions.stream()
//                        .map(t -> new AbstractMap.SimpleEntry<>(
//                                getColumnValue(t, destColumn), t
//                        ))
//                        .filter(e -> e.getKey() != null && !e.getKey().isBlank())
//                        .collect(Collectors.toMap(
//                                e -> e.getKey().trim().toUpperCase(),
//                                Map.Entry::getValue,
//                                (existing, replacement) -> existing
//                        ));
//
//        for (Transactions coreTx : coreTransactions) {
//
//            if (coreTx.getStatus() != null) continue;
//
//            String sourceValue = getColumnValue(coreTx, sourceColumn);
//            if (sourceValue == null || sourceValue.isBlank()) continue;
//
//            if (operator == Operator.EQUALS || operator == Operator.NOT_EQUALS) {
//
//                String key = sourceValue.trim().toUpperCase();
//                Transactions tpTx = tpMap.get(key);
//
//                if (tpTx != null &&
//                        evaluateOperator(
//                                operator,
//                                sourceValue,
//                                getColumnValue(tpTx, destColumn),
//                                null
//                        ) &&
//                        allRulesMatch(coreTx, tpTx, ruleConfigs)) {
//
//                    coreTx.setStatus(CONSTANTS.MATCH);
//                    tpTx.setStatus(CONSTANTS.MATCH);
//                }
//
//            } else {
//
//                for (Transactions tpTx : thirdPartyTransactions) {
//
//                    if (tpTx.getStatus() != null) continue;
//
//                    String destValue = getColumnValue(tpTx, destColumn);
//
//                    if (evaluateOperator(operator, sourceValue, destValue, null) &&
//                            allRulesMatch(coreTx, tpTx, ruleConfigs)) {
//
//                        coreTx.setStatus(CONSTANTS.MATCH);
//                        tpTx.setStatus(CONSTANTS.MATCH);
//                        break;
//                    }
//                }
//            }
//        }
//    }
//
//
//
//    private boolean evaluateRule(
//            Transactions coreTx,
//            Transactions tpTx,
//            MatchingRuleConfig rule) {
//
//        String sourceValue = getColumnValue(coreTx, rule.getSourceColumn());
//        String destValue   = getColumnValue(tpTx, rule.getDestinationColumn());
//
//        return evaluateOperator(
//                rule.getOperator(),
//                sourceValue,
//                destValue,
//                rule.getTolerance()
//        );
//    }
//
//    private boolean allRulesMatch(
//            Transactions coreTx,
//            Transactions tpTx,
//            List<MatchingRuleConfig> ruleConfigs) {
//
//        for (MatchingRuleConfig rule : ruleConfigs) {
//            if (!evaluateRule(coreTx, tpTx, rule)) {
//                return false;
//            }
//        }
//        return true;
//    }
//
//
//    private String getColumnValue(Transactions tx, String columnName) {
//        try {
//            Field field = Transactions.class.getDeclaredField(columnName);
//            field.setAccessible(true);
//
//            Object value = field.get(tx);
//            return value != null ? value.toString() : null;
//
//        } catch (NoSuchFieldException | IllegalAccessException e) {
//            throw new RuntimeException(
//                    "Invalid destination column: " + columnName, e
//            );
//        }
//    }
//
//
//    private BigDecimal convertToBigDecimal(String value) {
//        try {
//            return value != null ? new BigDecimal(value.trim()) : null;
//        } catch (NumberFormatException e) {
//            return null;
//        }
//    }
//
//
//
//    private boolean evaluateOperator(
//            Operator operator,
//            String sourceValue,
//            String destValue,
//            BigDecimal tolerance
//    ) {
//        String src = sourceValue != null ? sourceValue.trim() : null;
//        String dst = destValue != null ? destValue.trim() : null;
//
//        BigDecimal srcNum = convertToBigDecimal(src);
//        BigDecimal dstNum = convertToBigDecimal(dst);
//
//        boolean bothNumeric = srcNum != null && dstNum != null;
//
//        if (bothNumeric) {
//            BigDecimal diff = srcNum.subtract(dstNum).abs();
//
//            if (tolerance != null && tolerance.compareTo(BigDecimal.ZERO) > 0) {
//                return switch (operator) {
//                    case EQUALS -> diff.compareTo(tolerance) <= 0;
//                    case NOT_EQUALS -> diff.compareTo(tolerance) > 0;
//                    default -> false;
//                };
//            }
//
//            return switch (operator) {
//                case EQUALS -> srcNum.compareTo(dstNum) == 0;
//                case NOT_EQUALS -> srcNum.compareTo(dstNum) != 0;
//                default -> false;
//            };
//        }
//
//        return switch (operator) {
//
//            case EQUALS ->
//                    src != null && dst != null && src.equalsIgnoreCase(dst);
//
//            case NOT_EQUALS ->
//                    src != null && dst != null && !src.equalsIgnoreCase(dst);
//
//            case CONTAINS ->
//                    src != null && dst != null &&
//                            src.toUpperCase().contains(dst.toUpperCase());
//
//            case NOT_CONTAINS ->
//                    src != null && dst != null &&
//                            !src.toUpperCase().contains(dst.toUpperCase());
//
//            case EMPTY ->
//                    src == null || src.isBlank();
//
//            case NOT_EMPTY ->
//                    src != null && !src.isBlank();
//
//            case MATCH_REGEX ->
//                    src != null && dst != null && src.matches(dst);
//
//            case NOT_MATCH_REGEX ->
//                    src != null && dst != null && !src.matches(dst);
//        };
//    }
//
//
//
//    private String buildUniqueKey(Transactions tx) {
//        return String.join("|",
//                tx.getRrn(),
//                toStr(tx.getTranAmount()),
//                toStr(tx.getFeeAmount()),
//                tx.getTranType(),
//                tx.getTranId(),
//                toStr(tx.getTranDate()),
//                toStr(tx.getValueDate()),
//                toStr(tx.getReconDate()),
//                tx.getTranRemarks(),
//                tx.getTranParticular(),
//                tx.getStatementAccount(),
//                tx.getGlAccount(),
//                tx.getCustomerAccount(),
//                tx.getPhoneNumber(),
//                tx.getCardNumber(),
//                tx.getStatus(),
//                toStr(tx.getIsVerified()),
//                tx.getDescription(),
//
//                // Column A → Z
//                toStr(tx.getColumnA()),
//                toStr(tx.getColumnB()),
//                toStr(tx.getColumnC()),
//                toStr(tx.getColumnD()),
//                toStr(tx.getColumnE()),
//                tx.getColumnF(),
//                tx.getColumnG(),
//                tx.getColumnH(),
//                tx.getColumnI(),
//                tx.getColumnJ(),
//                tx.getColumnK(),
//                tx.getColumnL(),
//                tx.getColumnM(),
//                tx.getColumnN(),
//                toStr(tx.getColumnO()),
//                toStr(tx.getColumnP()),
//                toStr(tx.getColumnQ()),
//                toStr(tx.getColumnR()),
//                toStr(tx.getColumnS()),
//                toStr(tx.getColumnT()),
//                toStr(tx.getColumnU()),
//                toStr(tx.getColumnV()),
//                tx.getColumnW(),
//                tx.getColumnX(),
//                tx.getColumnY(),
//                tx.getColumnZ()
//        );
//    }
//
//    private String toStr(Object value) {
//        return value == null ? "NULL" : value.toString();
//    }
//
//    public TransactionSplitResult splitDuplicates(List<Transactions> transactions) {
//
//        Map<String, Transactions> uniqueMap = new HashMap<>();
//        List<Transactions> duplicates = new ArrayList<>();
//
//        for (Transactions tx : transactions) {
//            String key = buildUniqueKey(tx);
//
//            if (uniqueMap.containsKey(key)) {
//                duplicates.add(tx);
//            } else {
//                uniqueMap.put(key, tx);
//            }
//        }
//
//        return new TransactionSplitResult(
//                new ArrayList<>(uniqueMap.values()),
//                duplicates
//        );
//    }
//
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
//
//
//
//}