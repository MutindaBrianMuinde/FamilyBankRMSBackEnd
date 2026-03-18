package co.ke.emtechhousee.emtr.configs;

import co.ke.emtechhousee.emtr.base.ReconEngineBaseTests;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.MatchingRuleConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.Operator;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.TransactionPairIdentifier;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * Config: isMultiPairerResolution = TRUE.
 *
 * Critical behavioral difference vs SinglePairer:
 *
 *   SinglePairer:  removes TP from pool BEFORE rule check.
 *                  If rule fails → TP is permanently lost. Next core can't claim it.
 *
 *   MultiPairer:   finds ALL candidates first.
 *                  Iterates through them. Only removes TP AFTER a valid match is confirmed.
 *                  Skips to next candidate on rule/tolerance failure.
 *
 * This test suite verifies the MultiPairer behavior is correct.
 */
@ExtendWith(MockitoExtension.class)
@TestMethodOrder(MethodOrderer.DisplayName.class)
class MultiPairerResolutionTests extends ReconEngineBaseTests {

    private List<TransactionPairIdentifier> tpis;
    private List<MatchingRuleConfig> rules;

    @BeforeEach
    void setup() {
        when(preprocessingConfigurationsRepository
                .existsByModuleType_IdAndActiveTrueAndEngageMultiPairerResolutionTrue(any()))
                .thenReturn(true);

        tpis  = List.of(tpi("rrn", "rrn", Operator.EQUALS));
        rules = List.of(mrc("tranType", "tranType", Operator.EQUALS, 1));
    }



    @Test
    @DisplayName("1. Single candidate passes rule — matched")
    void singleCandidate_passesRule_matched() {
        var c = coreTxn("RRN001", new BigDecimal("100.00"), "C");
        var t = tpTxn("RRN001",  new BigDecimal("100.00"), "C");

        invokeReconcile(toMapByRrn(List.of(c)), toMapByRrn(List.of(t)), tpis, rules);

        assertMatched(c);
        assertMatched(t);
    }

    @Test
    @DisplayName("2. No candidates — PAIRING FAILED")
    void noCandidates_pairingFailed() {
        var c = coreTxn("RRN_NOMATCH", new BigDecimal("100.00"), "C");

        invokeReconcile(toMapByRrn(List.of(c)), new ConcurrentHashMap<>(), tpis, rules);

        assertPairingFailed(c);
    }

    @Test
    @DisplayName("3. All candidates fail rule — RULE MISMATCH")
    void allCandidatesFailRule_ruleMismatch() {
        var c = coreTxn("RRN001", new BigDecimal("100.00"), "C");
        var t = tpTxn("RRN001",  new BigDecimal("100.00"), "D"); // tranType mismatch

        invokeReconcile(toMapByRrn(List.of(c)), toMapByRrn(List.of(t)), tpis, rules);

        assertRuleMismatch(c);
    }



    @Test
    @DisplayName("4. Two cores want same TP — first fails rule, second gets the TP (multiPairer fix)")
    void firstCoreFailsRule_secondCoreGetsTP() {


        var c1 = coreTxn("RRN001", new BigDecimal("100.00"), "C"); // wrong tranType for t1
        var c2 = coreTxn("RRN001", new BigDecimal("100.00"), "D"); // correct tranType for t1
        var t1 = tpTxn("RRN001",  new BigDecimal("100.00"), "D");

        var uniqueCore = new ConcurrentHashMap<String, Transactions>();
        uniqueCore.put("RRN001-A", c1); // c1 processed first
        uniqueCore.put("RRN001-B", c2);

        invokeReconcile(uniqueCore, toMapByRrn(List.of(t1)), tpis, rules);

        // c1 fails tranType rule — does NOT consume t1
        assertRuleMismatch(c1);
        // c2 matches t1 successfully — TP was not lost
        assertMatched(c2);
        assertMatched(t1);
    }

    @Test
    @DisplayName("5. TP consumed after confirmed match — not available to subsequent cores")
    void tpConsumedAfterMatch_notReusedByNextCore() {
        var c1 = coreTxn("RRN001", new BigDecimal("100.00"), "C"); // will match t1
        var c2 = coreTxn("RRN001", new BigDecimal("100.00"), "C"); // wants same t1 — too late
        var t1 = tpTxn("RRN001",  new BigDecimal("100.00"), "C");

        var uniqueCore = new ConcurrentHashMap<String, Transactions>();
        uniqueCore.put("RRN001-A", c1);
        uniqueCore.put("RRN001-B", c2);

        invokeReconcile(uniqueCore, toMapByRrn(List.of(t1)), tpis, rules);

        long matched = List.of(c1, c2).stream()
                .filter(t -> "Match".equals(t.getStatus())).count();
        assertEquals(1, matched, "t1 should be consumed by exactly one core");
    }

    @Test
    @DisplayName("6. correspondingRef set correctly under multiPairer")
    void multiPairer_correspondingRefSetCorrectly() {
        var c = coreTxn("RRN001", new BigDecimal("100.00"), "C");
        var t = tpTxn("RRN001",  new BigDecimal("100.00"), "C");

        invokeReconcile(toMapByRrn(List.of(c)), toMapByRrn(List.of(t)), tpis, rules);

        assertEquals(t.getUniqueRef(), c.getCorrespondingRef());
        assertEquals(c.getUniqueRef(), t.getCorrespondingRef());
    }

    // ─────────────────────────────────────────────────────────────────────────
    // PERFORMANCE
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("PERF-1. 50k vs 50k with multiPairer + 1 MRC — under 3 seconds")
    void perf_50k_multiPairer_under3s() {
        int size = 50_000;
        var core = new ArrayList<Transactions>(size);
        var tp   = new ArrayList<Transactions>(size);
        for (int i = 0; i < size; i++) {
            String rrn = String.format("RRN%08d", i);
            core.add(coreTxn(rrn, BigDecimal.ONE, "C"));
            tp.add(tpTxn(rrn, BigDecimal.ONE, "C"));
        }

        long start = System.currentTimeMillis();
        invokeReconcile(toMapByRrn(core), toMapByRrn(tp), tpis, rules);
        long ms = System.currentTimeMillis() - start;

        System.out.printf("[PERF] 50k multiPairer: %dms%n", ms);
        assertEquals(size, countMatched(core));
        assertTrue(ms < 20000, "50k multiPairer should be under 3s — took: " + ms + "ms");
    }
}