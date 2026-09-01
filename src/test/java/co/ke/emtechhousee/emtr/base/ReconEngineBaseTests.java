package co.ke.emtechhousee.emtr.base;


import co.ke.emtechhousee.emtr.ReconEngine.services.recon.ReconciliationEngine;
import co.ke.emtechhousee.emtr.ReconEngine.helperClasses.ReconHelperMethods;
import co.ke.emtechhousee.emtr.ReconEngine.services.variancelogic.VarianceTracking;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.ReconEngine.utils.BatchPersister;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.AuditTrailProvider;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.repository.MatchingConfigRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.MatchingRuleConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.Operator;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.TransactionPairIdentifier;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleSession;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.PreprocessingConfigurationsRepository;
import co.ke.emtechhousee.emtr.Utils.GLBalances.Model.GLBalance;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Service.ReconMgtService;
import co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.Repository.ReconStatusRepo;
import co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.Service.ReconStatusService;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleSessionRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Service.SubsidiaryConfigImpl;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.TransactionPrefrenceRepository;
import co.ke.emtechhousee.emtr.ReconEngine.services.recon.ReconLockRegistry;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.TransactionsRepository;

import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

/**
 * Base for all ReconciliationEngine tests.
 *
 * Tests use @InjectMocks so they test the ACTUAL ReconciliationEngine.
 * Only infrastructure dependencies (DB, file I/O, audit) are mocked.
 * The matching logic itself runs for real.
 *
 * invokeReconcile() calls the actual private reconcile() via reflection,
 * bypassing executeReconciliation() so we can inject transactions directly
 * without needing file I/O or DB reads.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
public abstract class ReconEngineBaseTests {


    @InjectMocks
    protected ReconciliationEngine engine;
    @Mock protected PreprocessingConfigurationsRepository preprocessingConfigurationsRepository;
    @Mock protected ReconHelperMethods helperMethods;
    @Mock protected VarianceTracking varianceTracking;
    @Mock protected ReconStatusRepo reconStatusRepo;
    @Mock protected ReconStatusService reconStatusService;
    @Mock protected AuditTrailProvider audit;
    @Mock protected SubsidiaryConfigImpl subsidiaryConfigImpl;
    @Mock protected ReconMgtService reconMgtService;
    @Mock protected MatchingConfigRepository matchingConfigRepository;
    @Mock protected GlMaintenanceRepository glMaintenanceRepository;
    @Mock protected ModuleTypeRepo moduleTypeRepo;
    @Mock protected BatchPersister batchPersister;
    @Mock protected TransactionsRepository transactionsRepository;
    @Mock protected TransactionPrefrenceRepository transactionPrefenceRepository;
    @Mock protected ModuleSessionRepository moduleSessionRepository;
    @Mock protected ReconLockRegistry lockRegistry;
    @Mock protected EntityManager entityManager;

    protected GlMaintenance defaultGl;
    protected ModuleType defaultModuleType;

    @BeforeEach
    void baseSetup() {
        defaultGl = buildGl(1L, "TEST_GL", BigDecimal.ZERO);
        defaultModuleType = buildModuleType(false, false);

        // reconcile() always calls these two — stub them for every test
        when(preprocessingConfigurationsRepository
                .existsByModuleType_IdAndActiveTrueAndEngageValueStreamingTrue(any()))
                .thenReturn(false);
        when(preprocessingConfigurationsRepository
                .existsByModuleType_IdAndActiveTrueAndEngageMultiPairerResolutionTrue(any()))
                .thenReturn(false);

        // reconStatusRepo — returns empty list so toBeKept is empty (no outstanding processing)
        when(reconStatusRepo.findReconStatusesToBeCarriedForward(any()))
                .thenReturn(List.of());

        // subsidiaryConfigImpl — used in audit.log inside reconcile()
        when(subsidiaryConfigImpl.getFullNameOrEmail())
                .thenReturn("test@recon.com");

        // varianceTracking — void methods, do nothing by default
        doNothing().when(varianceTracking).trackPerGl(any());
        doNothing().when(varianceTracking).recordMatchedTxn(any(), any(), any());
        doNothing().when(varianceTracking).recordUnmatchedTxn(any(), any(), any(), any());
        doNothing().when(varianceTracking).persistAllVariances(any(), any());
        doNothing().when(varianceTracking).persistUnmatchedVariances(any(), any(), any(), any(), any());
        when(varianceTracking.getUnmatchedTotalsPerGl()).thenReturn(Collections.emptyMap());
        doNothing().when(varianceTracking).cleanUp();

        // reconStatusService.classifyRecords — void, do nothing
        doNothing().when(reconStatusService).classifyRecords(any(), any(), anyLong(), any(Date.class), anyLong());

        // audit.log — void, do nothing
        doNothing().when(audit).log(any(), any(), any(), any(), any());

        // helperMethods — void stubs
        doNothing().when(helperMethods).keepOutstandingStatusesOnce(any(), any(), any(), any(), any());
        when(helperMethods.isAmountColumn(any())).thenAnswer(inv -> {
            String col = inv.getArgument(0);
            return col != null && col.toLowerCase().contains("amount");
        });
        when(helperMethods.safeBigDecimal(any())).thenAnswer(inv -> {
            Object o = inv.getArgument(0);
            if (o == null) return BigDecimal.ZERO;
            try { return new BigDecimal(o.toString()); } catch (Exception e) { return BigDecimal.ZERO; }
        });

        // batchPersister — do nothing (we are not testing persistence in matching tests)
        doNothing().when(batchPersister).saveBatch(any(), anyInt(), anyInt());
    }



    /**
     * Minimal overload — uses defaultModuleType, defaultGl, rrnKeyFn for both sides,
     * no duplicates, no charges, no bridge records.
     */
    protected void invokeReconcile(Map<String, Transactions> uniqueCore,
                                   Map<String, Transactions> uniqueTp,
                                   List<TransactionPairIdentifier> tpis,
                                   List<MatchingRuleConfig> rules) {
        invokeReconcile(defaultModuleType, List.of(defaultGl),
                uniqueCore, uniqueTp,
                List.of(), List.of(),
                tpis, rules,
                new Date(),
                rrnKeyFn(), rrnKeyFn(), Collections.emptyList());
    }

    /**
     * Full overload — explicit moduleType, gls, key functions, duplicates.
     */
    protected void invokeReconcile(ModuleType moduleType,
                                   List<GlMaintenance> gls,
                                   Map<String, Transactions> uniqueCore,
                                   Map<String, Transactions> uniqueTp,
                                   List<Transactions> coreDups,
                                   List<Transactions> tpDups,
                                   List<TransactionPairIdentifier> tpis,
                                   List<MatchingRuleConfig> rules,
                                   Date processingDate,
                                   Function<Transactions, String> coreKeyFn,
                                   Function<Transactions, String> tpKeyFn,
                                   List<GLBalance> glBalances) {
        try {
            Method reconcile = ReconciliationEngine.class.getDeclaredMethod(
                    "reconcile",
                    ModuleType.class,
                    List.class,      // gls
                    Map.class,       // uniqueCoreTransactions
                    Map.class,       // uniqueThirdPartyTransactions
                    List.class,      // coreDuplicates
                    List.class,      // thirdPartyDuplicates
                    List.class,      // tpis
                    List.class,      // rules
                    Date.class,      // processingDate
                    Function.class,  // coreKeyFn
                    Function.class,  // tpKeyFn
                    List.class,      // chargesCore
                    List.class,      // chargesThirdParty
                    List.class,      //   bridgeRecords
                    ModuleSession.class,//
                    List.class
            );
            reconcile.setAccessible(true);
            reconcile.invoke(engine,
                    moduleType,
                    gls,
                    uniqueCore,
                    uniqueTp,
                    coreDups,
                    tpDups,
                    tpis,
                    rules,
                    processingDate,
                    coreKeyFn,
                    tpKeyFn,
                    List.of(),   // chargesCore
                    List.of(),   // chargesThirdParty
                    List.of(),
                    null,//
                    glBalances
            );
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause();
            if (cause instanceof RuntimeException re) throw re;
            if (cause instanceof Error err) throw err;
            throw new RuntimeException(cause);
        } catch (NoSuchMethodException e) {
            throw new AssertionError(
                    "reconcile() method signature has changed — update test invoker.\n" + e.getMessage(), e);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // ModuleType builders
    // ─────────────────────────────────────────────────────────────────────────

    protected ModuleType buildModuleType(boolean manyToMany, boolean glAccMatch) {
        ModuleType m = new ModuleType();
        m.setId(1L);
        m.setModuleName("TEST_MODULE");
        m.setHasManyToManyMatching(manyToMany);
        m.setGlNumberMatchWithStatementAccount(glAccMatch);
        m.setHasSessions(false);
        m.setStatus(true);
        m.setHasBridgeFile(false);
        m.setIsCoreCombinedFiles(false);
        m.setIsThirdPartyCombinedFiles(false);
        return m;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // GlMaintenance builders
    // ─────────────────────────────────────────────────────────────────────────

    protected GlMaintenance buildGl(Long id, String name, BigDecimal tolerance) {
        GlMaintenance gl = new GlMaintenance();
        gl.setId(id);
        gl.setGlName(name);
        gl.setTolerance(tolerance);
        gl.setGlNumber("GL" + id);
        gl.setStatementAccountNumber("STMT" + id);
        return gl;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Transactions builders — use the ACTUAL Transactions entity
    // ─────────────────────────────────────────────────────────────────────────

    protected Transactions coreTxn(String rrn, BigDecimal amount) {
        return buildTxn(rrn, "C-" + rrn, amount, "C", SourceType.SOURCE, defaultGl);
    }

    protected Transactions coreTxn(String rrn, BigDecimal amount, String tranType) {
        return buildTxn(rrn, "C-" + rrn, amount, tranType, SourceType.SOURCE, defaultGl);
    }

    protected Transactions coreTxn(String rrn, BigDecimal amount, GlMaintenance gl) {
        return buildTxn(rrn, "C-" + rrn, amount, "C", SourceType.SOURCE, gl);
    }

    protected Transactions tpTxn(String rrn, BigDecimal amount) {
        return buildTxn(rrn, "T-" + rrn, amount, "C", SourceType.DESTINATION, defaultGl);
    }

    protected Transactions tpTxn(String rrn, BigDecimal amount, String tranType) {
        return buildTxn(rrn, "T-" + rrn, amount, tranType, SourceType.DESTINATION, defaultGl);
    }

    protected Transactions tpTxn(String rrn, BigDecimal amount, GlMaintenance gl) {
        return buildTxn(rrn, "T-" + rrn, amount, "C", SourceType.DESTINATION, gl);
    }

    private Transactions buildTxn(String rrn, String tranId, BigDecimal amount,
                                  String tranType, SourceType source, GlMaintenance gl) {
        return Transactions.builder()
                .rrn(rrn)
                .tranId(tranId)
                .tranAmount(amount)
                .tranType(tranType)
                .source(source)
                .status("PENDING")
                .reconDate(new Date())
                .lastCheckedDate(new Date())
                .uniqueRef(UUID.randomUUID().toString())
                .glMaintenance(gl)
                .outstandingTrackers(new ArrayList<>())
                .build();
    }

    // ─────────────────────────────────────────────────────────────────────────
    // TPI builders
    // ─────────────────────────────────────────────────────────────────────────

    protected TransactionPairIdentifier tpi(String srcCol, String dstCol, Operator op) {
        TransactionPairIdentifier t = new TransactionPairIdentifier();
        t.setId(1L);
        t.setSourceColumn(srcCol);
        t.setDestinationColumn(dstCol);
        t.setOperator(op);
        t.setStatus(true);
        return t;
    }

    protected TransactionPairIdentifier tpi(String srcCol, String dstCol, Operator op,
                                            String value, Integer group) {
        TransactionPairIdentifier t = tpi(srcCol, dstCol, op);
        t.setValue(value);
        t.setPairGroup(group);
        return t;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // MRC builders
    // ─────────────────────────────────────────────────────────────────────────

    protected MatchingRuleConfig mrc(String srcCol, String dstCol, Operator op, int priority) {
        MatchingRuleConfig m = new MatchingRuleConfig();
        m.setSourceColumn(srcCol);
        m.setDestinationColumn(dstCol);
        m.setOperator(op);
        m.setPriority(priority);
        m.setStatus(true);
        m.setTolerance(null);
        return m;
    }

    protected MatchingRuleConfig mrcWithTolerance(String srcCol, String dstCol,
                                                  Operator op, int priority,
                                                  BigDecimal tolerance) {
        MatchingRuleConfig m = mrc(srcCol, dstCol, op, priority);
        m.setTolerance(tolerance);
        return m;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Map builders
    // ─────────────────────────────────────────────────────────────────────────

    protected Map<String, Transactions> toMapByRrn(List<Transactions> txns) {
        return toMap(txns, Transactions::getRrn);
    }

    protected Map<String, Transactions> toMap(List<Transactions> txns,
                                              Function<Transactions, String> keyFn) {
        Map<String, Transactions> map = new ConcurrentHashMap<>();
        txns.forEach(t -> {
            String key = keyFn.apply(t);
            if (key != null) map.putIfAbsent(key, t);
        });
        return map;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Key functions
    // ─────────────────────────────────────────────────────────────────────────

    protected Function<Transactions, String> rrnKeyFn() {
        return Transactions::getRrn;
    }

    protected Function<Transactions, String> tranIdKeyFn() {
        return Transactions::getTranId;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Assertion helpers
    // ─────────────────────────────────────────────────────────────────────────

    protected void assertMatched(Transactions txn) {
        assertEquals("Match", txn.getStatus(),
                "Expected MATCH — RRN: " + txn.getRrn()
                        + " | status: " + txn.getStatus()
                        + " | reason: " + txn.getExceptionReason());
    }

    protected void assertNotMatched(Transactions txn) {
        assertNotEquals("Match", txn.getStatus(),
                "Expected NOT MATCH but was MATCH — RRN: " + txn.getRrn());
    }

    protected void assertPairingFailed(Transactions txn) {
        assertNotMatched(txn);
        assertNotNull(txn.getExceptionReason(),
                "exceptionReason should be set on unmatched txn — RRN: " + txn.getRrn());
        assertTrue(txn.getExceptionReason().toLowerCase().contains("pairing failed")
                        || txn.getDescription() != null && txn.getDescription().toLowerCase().contains("pairing failed"),
                "Expected PAIRING FAILED reason, got: " + txn.getExceptionReason()
                        + " | desc: " + txn.getDescription());
    }

    protected void assertRuleMismatch(Transactions txn) {
        assertNotMatched(txn);
        assertEquals("RULE MISMATCH", txn.getExceptionReason(),
                "Expected RULE MISMATCH — RRN: " + txn.getRrn());
    }

    protected void assertAmountMismatch(Transactions txn) {
        assertNotMatched(txn);
        assertEquals("AMOUNT MISMATCH", txn.getExceptionReason(),
                "Expected AMOUNT MISMATCH — RRN: " + txn.getRrn());
    }

    protected long countMatched(List<Transactions> txns) {
        return txns.stream().filter(t -> "Match".equals(t.getStatus())).count();
    }

    protected long countUnmatched(List<Transactions> txns) {
        return txns.stream().filter(t -> !"Match".equals(t.getStatus())).count();
    }
}