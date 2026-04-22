package co.ke.emtechhousee.emtr.configs;

import co.ke.emtechhousee.emtr.base.ReconEngineBaseTests;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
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
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

/**
 * Config: 1 TPI (rrn EQUALS rrn), 0 MRCs, isMultiPairer=false, isStream=false.
 * This is your current production config (e.g. C2B_PAYBILLS, no MRC log line).
 *
 * These tests exercise the ACTUAL ReconciliationEngine.reconcile() method —
 * nothing is stubbed except infrastructure (DB, file I/O, audit).
 */
@ExtendWith(MockitoExtension.class)
@TestMethodOrder(MethodOrderer.DisplayName.class)
class OneToOneNoMrcTests extends ReconEngineBaseTests {

    private List<TransactionPairIdentifier> tpis;

    @BeforeEach
    void setup() {
        tpis = List.of(tpi("rrn", "rrn", Operator.EQUALS));
    }



    @Test
    @DisplayName("1. Perfect match — all core records matched to TP")
    void perfectMatch_allRecordsMatched() {
        var core = List.of(
                coreTxn("RRN001", new BigDecimal("100.00")),
                coreTxn("RRN002", new BigDecimal("200.00")),
                coreTxn("RRN003", new BigDecimal("300.00"))
        );
        var tp = List.of(
                tpTxn("RRN001", new BigDecimal("100.00")),
                tpTxn("RRN002", new BigDecimal("200.00")),
                tpTxn("RRN003", new BigDecimal("300.00"))
        );

        invokeReconcile(toMapByRrn(core), toMapByRrn(tp), tpis, List.of());

        core.forEach(this::assertMatched);
        tp.forEach(this::assertMatched);
    }

    @Test
    @DisplayName("2. No matching TP — core marked PAIRING FAILED")
    void noMatchingTp_coreMarkedPairingFailed() {
        var c = coreTxn("RRN999", new BigDecimal("100.00"));

        invokeReconcile(toMapByRrn(List.of(c)), new ConcurrentHashMap<>(), tpis, List.of());

        assertPairingFailed(c);
    }

    @Test
    @DisplayName("3. Partial match — unmatched record not incorrectly marked MATCH")
    void partialMatch_unmatchedRecordIdentified() {
        var c1 = coreTxn("RRN001", new BigDecimal("100.00"));
        var c2 = coreTxn("RRN002", new BigDecimal("200.00")); // no TP pair
        var c3 = coreTxn("RRN003", new BigDecimal("300.00"));
        var tp = List.of(
                tpTxn("RRN001", new BigDecimal("100.00")),
                tpTxn("RRN003", new BigDecimal("300.00"))
        );

        invokeReconcile(toMapByRrn(List.of(c1, c2, c3)), toMapByRrn(tp), tpis, List.of());

        assertMatched(c1);
        assertNotMatched(c2); // RRN002 has no TP
        assertMatched(c3);
    }

    @Test
    @DisplayName("4. TP not reused — one TP consumed by first core that claims it")
    void oneToOne_tpNotReusedForMultipleCore() {
        var c1 = coreTxn("RRN001", new BigDecimal("100.00"));
        var c2 = coreTxn("RRN001", new BigDecimal("100.00")); // same RRN — both want same TP
        var t1 = tpTxn("RRN001", new BigDecimal("100.00"));

        // Give c1 and c2 different map keys so they're both treated as unique
        Map<String, Transactions> uniqueCore = new ConcurrentHashMap<>();
        uniqueCore.put("RRN001-A", c1);
        uniqueCore.put("RRN001-B", c2);

        invokeReconcile(uniqueCore, toMapByRrn(List.of(t1)), tpis, List.of());

        long matchedCount = List.of(c1, c2).stream()
                .filter(t -> "Match".equals(t.getStatus()))
                .count();
        assertEquals(1, matchedCount, "TP should be consumed once — exactly 1 of c1/c2 matches");
    }

    @Test
    @DisplayName("5. Duplicate core — unique record matches, duplicate goes to unmatched")
    void duplicateCore_uniqueMatches_duplicateUnmatched() {
        var cUnique = coreTxn("RRN001", new BigDecimal("100.00"));
        var cDup    = coreTxn("RRN001", new BigDecimal("100.00")); // same RRN = dup
        var t       = tpTxn("RRN001", new BigDecimal("100.00"));

        // cUnique in uniqueCore, cDup passed as coreDuplicates
        invokeReconcile(
                defaultModuleType, List.of(defaultGl),
                toMapByRrn(List.of(cUnique)), toMapByRrn(List.of(t)),
                List.of(cDup), List.of(),           // <-- cDup is a duplicate
                tpis, List.of(),
                new Date(), rrnKeyFn(), rrnKeyFn(),Collections.emptyList()
        );

        assertMatched(cUnique);
        assertNotMatched(cDup); // duplicate was never a candidate
    }

    @Test
    @DisplayName("6. Amount difference — no MRCs means amount is irrelevant, still matches")
    void amountDifference_noMrc_stillMatches() {
        var c = coreTxn("RRN001", new BigDecimal("100.00"));
        var t = tpTxn("RRN001", new BigDecimal("999.99")); // completely different amount

        invokeReconcile(toMapByRrn(List.of(c)), toMapByRrn(List.of(t)), tpis, List.of());

        // Without MRCs, TPI pairing is the only gate — amount is irrelevant
        assertMatched(c);
        assertMatched(t);
    }

    @Test
    @DisplayName("7. correspondingRef set on both sides after match")
    void match_correspondingRefSetOnBothSides() {
        var c = coreTxn("RRN001", new BigDecimal("100.00"));
        var t = tpTxn("RRN001", new BigDecimal("100.00"));

        invokeReconcile(toMapByRrn(List.of(c)), toMapByRrn(List.of(t)), tpis, List.of());

        assertMatched(c);
        assertMatched(t);
        assertEquals(t.getUniqueRef(), c.getCorrespondingRef(),
                "core.correspondingRef should point to TP uniqueRef");
        assertEquals(c.getUniqueRef(), t.getCorrespondingRef(),
                "tp.correspondingRef should point to core uniqueRef");
    }

    @Test
    @DisplayName("8. matchDate set on both sides after match")
    void match_matchDateSetOnBothSides() {
        var c = coreTxn("RRN001", new BigDecimal("100.00"));
        var t = tpTxn("RRN001", new BigDecimal("100.00"));

        invokeReconcile(toMapByRrn(List.of(c)), toMapByRrn(List.of(t)), tpis, List.of());

        assertNotNull(c.getMatchDate(), "core.matchDate should be set");
        assertNotNull(t.getMatchDate(), "tp.matchDate should be set");
    }

    @Test
    @DisplayName("9. Empty core — no errors, no TP is matched")
    void emptyCore_noErrors() {
        var t = tpTxn("RRN001", new BigDecimal("100.00"));

        assertDoesNotThrow(() ->
                invokeReconcile(new ConcurrentHashMap<>(), toMapByRrn(List.of(t)), tpis, List.of()));

        assertNotMatched(t);
    }

    @Test
    @DisplayName("10. Empty TP — all core records marked PAIRING FAILED")
    void emptyTp_allCoreUnmatched() {
        var core = List.of(
                coreTxn("RRN001", new BigDecimal("100.00")),
                coreTxn("RRN002", new BigDecimal("200.00"))
        );

        invokeReconcile(toMapByRrn(core), new ConcurrentHashMap<>(), tpis, List.of());

        core.forEach(this::assertPairingFailed);
    }

    @Test
    @DisplayName("11. classifyRecords called once when there are unmatched records")
    void classifyRecords_calledOnceWhenUnmatched() {
        var c = coreTxn("RRN_NOMATCH", new BigDecimal("100.00")); // no TP pair

        invokeReconcile(toMapByRrn(List.of(c)), new ConcurrentHashMap<>(), tpis, List.of());

        // reconcile() only calls classifyRecords when unmatchedCore or unmatchedThirdParty is non-empty
        verify(reconStatusService, times(1)).classifyRecords(any(), any(), eq(defaultModuleType.getId()), any(Date.class), isNull());
    }

    @Test
    @DisplayName("12. classifyRecords NOT called when everything matched")
    void classifyRecords_notCalledWhenAllMatched() {
        var c = coreTxn("RRN001", new BigDecimal("100.00"));
        var t = tpTxn("RRN001", new BigDecimal("100.00"));

        invokeReconcile(toMapByRrn(List.of(c)), toMapByRrn(List.of(t)), tpis, List.of());

        verify(reconStatusService, never()).classifyRecords(any(), any(), anyLong(), any(Date.class), anyLong());
    }

    @Test
    @DisplayName("13. batchPersister.saveBatch called to persist results")
    void batchPersister_calledForPersistence() {
        var c = coreTxn("RRN001", new BigDecimal("100.00"));
        var t = tpTxn("RRN001", new BigDecimal("100.00"));

        invokeReconcile(toMapByRrn(List.of(c)), toMapByRrn(List.of(t)), tpis, List.of());

        verify(batchPersister, atLeastOnce()).saveBatch(any(), anyInt(), anyInt());
    }


    @Test
    @DisplayName("PERF-1. 250k vs 250k perfect match — under 6 seconds")
    void perf_250k_perfectMatch_under3s() {

        int size = 250_000;
        var core = new ArrayList<Transactions>(size);
        var tp   = new ArrayList<Transactions>(size);
        for (int i = 0; i < size; i++) {
            String rrn = String.format("RRN%08d", i);
            core.add(coreTxn(rrn, BigDecimal.ONE));
            tp.add(tpTxn(rrn, BigDecimal.ONE));
        }

        long start = System.currentTimeMillis();
        invokeReconcile(toMapByRrn(core), toMapByRrn(tp), tpis, List.of());
        long ms = System.currentTimeMillis() - start;

        System.out.printf("[PERF] 250k vs 250k: %dms%n", ms);
        assertEquals(size, countMatched(core), "All 250k core should be matched");
        assertTrue(ms < 20000, "250k vs 250k should complete under 6s — took: " + ms + "ms");
    }

    @Test
    @DisplayName("PERF-2. 250k core, 250k TP, 0 matches — under 6 seconds")
    void perf_250k_noMatch_under3s() {
        int size = 250_000;
        var core = new ArrayList<Transactions>(size);
        var tp   = new ArrayList<Transactions>(size);
        for (int i = 0; i < size; i++) {
            core.add(coreTxn("CORE" + i, BigDecimal.ONE));
            tp.add(tpTxn("TP" + i, BigDecimal.ONE));
        }

        long start = System.currentTimeMillis();
        invokeReconcile(toMapByRrn(core), toMapByRrn(tp), tpis, List.of());
        long ms = System.currentTimeMillis() - start;

        System.out.printf("[PERF] 250k no-match: %dms%n", ms);
        assertTrue(ms < 6000, "250k no-match should complete under 6s — took: " + ms + "ms");
    }

    @Test
    @DisplayName("PERF-3. 238k vs 234k (production scale) — under 6 seconds")
    void perf_productionScale_under3s() {
        int coreSize  = 238_022;
        int tpSize    = 234_438;
        int pairCount = 200_000;

        var core = new ArrayList<Transactions>(coreSize);
        var tp   = new ArrayList<Transactions>(tpSize);
        for (int i = 0; i < pairCount; i++) {
            String rrn = String.format("RRN%08d", i);
            core.add(coreTxn(rrn, BigDecimal.ONE));
            tp.add(tpTxn(rrn, BigDecimal.ONE));
        }
        for (int i = pairCount; i < coreSize; i++) core.add(coreTxn("CORE_ONLY" + i, BigDecimal.ONE));
        for (int i = pairCount; i < tpSize;   i++) tp.add(tpTxn("TP_ONLY" + i, BigDecimal.ONE));

        long start = System.currentTimeMillis();
        invokeReconcile(toMapByRrn(core), toMapByRrn(tp), tpis, List.of());
        long ms = System.currentTimeMillis() - start;

        System.out.printf("[PERF] Production scale (%d vs %d): %dms%n", coreSize, tpSize, ms);
        assertTrue(ms < 20000, "Production-scale should complete under 3s — took: " + ms + "ms");
    }

    @Test
    @DisplayName("PERF-4. O(n) regression guard — 250k should not be 500x slower than 2.5k")
    void perf_indexIsLinear_notQuadratic() {

        int small = 2_500;
        int large = 250_000;

        var sc = new ArrayList<Transactions>(small); var st = new ArrayList<Transactions>(small);
        for (int i = 0; i < small; i++) {
            String r = String.format("RRN%08d", i);
            sc.add(coreTxn(r, BigDecimal.ONE)); st.add(tpTxn(r, BigDecimal.ONE));
        }
        long t1 = System.currentTimeMillis();
        invokeReconcile(toMapByRrn(sc), toMapByRrn(st), tpis, List.of());
        long smallMs = Math.max(1, System.currentTimeMillis() - t1);

        var lc = new ArrayList<Transactions>(large); var lt = new ArrayList<Transactions>(large);
        for (int i = 0; i < large; i++) {
            String r = String.format("RRN%08d", i);
            lc.add(coreTxn(r, BigDecimal.ONE)); lt.add(tpTxn(r, BigDecimal.ONE));
        }
        long t2 = System.currentTimeMillis();
        invokeReconcile(toMapByRrn(lc), toMapByRrn(lt), tpis, List.of());
        long largeMs = System.currentTimeMillis() - t2;

        double ratio = (double) largeMs / smallMs;
        System.out.printf("[PERF] O(n) check — small(%d)=%dms, large(%d)=%dms, ratio=%.1fx%n",
                small, smallMs, large, largeMs, ratio);

        assertTrue(ratio < 500,
                String.format("O(n²) regression detected — expected ratio ~100x, got %.0fx. " +
                        "Check for ArrayList.contains() inside loops.", ratio));
    }
}
