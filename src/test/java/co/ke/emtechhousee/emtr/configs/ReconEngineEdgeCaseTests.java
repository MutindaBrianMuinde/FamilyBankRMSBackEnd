package co.ke.emtechhousee.emtr.configs;

import co.ke.emtechhousee.emtr.base.ReconEngineBaseTests;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.Operator;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.TransactionPairIdentifier;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Edge cases — nulls, empty inputs, special characters, amount boundaries.
 * The engine should never throw an unchecked exception from matching logic.
 */
@ExtendWith(MockitoExtension.class)
@TestMethodOrder(MethodOrderer.DisplayName.class)
class ReconEngineEdgeCaseTests extends ReconEngineBaseTests {

    private List<TransactionPairIdentifier> tpis;

    @BeforeEach
    void setup() {
        tpis = List.of(tpi("rrn", "rrn", Operator.EQUALS));
    }


    @Test
    @DisplayName("1. Both core and TP empty — no error, empty result")
    void bothEmpty_noError() {
        assertDoesNotThrow(() ->
                invokeReconcile(new ConcurrentHashMap<>(), new ConcurrentHashMap<>(), tpis, List.of()));
    }

    @Test
    @DisplayName("2. Null tranAmount on both sides — no NPE")
    void nullAmount_bothSides_noNpe() {
        var c = coreTxn("RRN001", null);
        var t = tpTxn("RRN001", null);

        assertDoesNotThrow(() ->
                invokeReconcile(toMapByRrn(List.of(c)), toMapByRrn(List.of(t)), tpis, List.of()));
    }

    @Test
    @DisplayName("3. Null tranAmount with amount MRC — no NPE, handled gracefully")
    void nullAmount_amountMrc_noNpe() {
        var c = coreTxn("RRN001", null);
        var t = tpTxn("RRN001", null);
        var rules = List.of(mrcWithTolerance("tranAmount", "tranAmount", Operator.EQUALS, 1, BigDecimal.ZERO));

        assertDoesNotThrow(() ->
                invokeReconcile(toMapByRrn(List.of(c)), toMapByRrn(List.of(t)), tpis, rules));
    }

    @Test
    @DisplayName("4. Null tranRemarks — engine does not crash on null field access")
    void nullTranRemarks_noNpe() {
        var c = coreTxn("RRN001", BigDecimal.ONE);
        c.setTranRemarks(null);
        var t = tpTxn("RRN001", BigDecimal.ONE);
        t.setTranRemarks(null);

        assertDoesNotThrow(() ->
                invokeReconcile(toMapByRrn(List.of(c)), toMapByRrn(List.of(t)), tpis, List.of()));
    }


    @Test
    @DisplayName("5. Zero amounts on both sides — matched")
    void zeroAmount_matched() {
        var c = coreTxn("RRN001", BigDecimal.ZERO);
        var t = tpTxn("RRN001", BigDecimal.ZERO);
        var rules = List.of(mrcWithTolerance("tranAmount", "tranAmount", Operator.EQUALS, 1, BigDecimal.ZERO));

        invokeReconcile(toMapByRrn(List.of(c)), toMapByRrn(List.of(t)), tpis, rules);

        assertMatched(c);
    }

    @Test
    @DisplayName("6. Very large amounts — no arithmetic overflow")
    void largeAmounts_noOverflow() {
        var amount = new BigDecimal("99999999999999.99");
        var c = coreTxn("RRN001", amount);
        var t = tpTxn("RRN001", amount);
        var rules = List.of(mrcWithTolerance("tranAmount", "tranAmount", Operator.EQUALS, 1, BigDecimal.ZERO));

        assertDoesNotThrow(() ->
                invokeReconcile(toMapByRrn(List.of(c)), toMapByRrn(List.of(t)), tpis, rules));

        assertMatched(c);
    }

    @Test
    @DisplayName("7. Negative amounts — tolerance comparison works correctly")
    void negativeAmounts_toleranceCorrect() {
        var c = coreTxn("RRN001", new BigDecimal("-100.00"));
        var t = tpTxn("RRN001",  new BigDecimal("-100.00"));
        var rules = List.of(mrcWithTolerance("tranAmount", "tranAmount", Operator.EQUALS, 1, BigDecimal.ZERO));

        invokeReconcile(toMapByRrn(List.of(c)), toMapByRrn(List.of(t)), tpis, rules);

        assertMatched(c);
    }



    @Test
    @DisplayName("8. RRN with special characters — matched correctly")
    void specialCharacterRrn_matched() {
        String rrn = "RRN/001-ABC_XYZ@2026#TEST";
        var c = coreTxn(rrn, BigDecimal.ONE);
        var t = tpTxn(rrn, BigDecimal.ONE);

        invokeReconcile(toMapByRrn(List.of(c)), toMapByRrn(List.of(t)), tpis, List.of());

        assertMatched(c);
    }

    @Test
    @DisplayName("9. RRN with leading/trailing whitespace — no match (not trimmed by engine)")
    void whitespaceRrn_noMatch() {
        var c = coreTxn("RRN001",      BigDecimal.ONE);
        var t = tpTxn(" RRN001 ",     BigDecimal.ONE); // leading/trailing space

        // TP key will be " RRN001 " — different from "RRN001" — no match expected
        invokeReconcile(toMapByRrn(List.of(c)), toMapByRrn(List.of(t)), tpis, List.of());

        assertNotMatched(c);
    }



    @Test
    @DisplayName("10. Duplicate TP in list — putIfAbsent keeps only first, second never in pool")
    void duplicateTp_onlyFirstInPool() {
        var c  = coreTxn("RRN001", BigDecimal.ONE);
        var t1 = tpTxn("RRN001",  BigDecimal.ONE);
        var t2 = tpTxn("RRN001",  BigDecimal.ONE); // same RRN = duplicate

        // toMapByRrn uses putIfAbsent — t2 is dropped from uniqueTp
        var uniqueTp = toMapByRrn(List.of(t1, t2));
        assertEquals(1, uniqueTp.size(), "Only 1 TP should be in the map (duplicate dropped)");

        invokeReconcile(toMapByRrn(List.of(c)), uniqueTp, tpis, List.of());

        assertMatched(c);
        assertMatched(t1);
        assertNotMatched(t2); // t2 was never in the pool
    }

    @Test
    @DisplayName("11. coreDuplicates passed in — they end up in unmatchedCore, not matched")
    void coreDuplicates_endUpInUnmatched() {
        var cUnique = coreTxn("RRN001", BigDecimal.ONE);
        var cDup    = coreTxn("RRN001", BigDecimal.ONE); // duplicate
        var t       = tpTxn("RRN001",  BigDecimal.ONE);

        invokeReconcile(
                defaultModuleType, List.of(defaultGl),
                toMapByRrn(List.of(cUnique)), toMapByRrn(List.of(t)),
                List.of(cDup), List.of(),
                tpis, List.of(),
                new java.util.Date(), rrnKeyFn(), rrnKeyFn(), Collections.emptyList()
        );

        assertMatched(cUnique);
        // cDup goes to unmatchedCore via `unmatchedCore.addAll(coreDuplicates)` in reconcile()
        assertNotMatched(cDup);
    }


    @Test
    @DisplayName("12. Single matched pair — exactly 1 pair result")
    void singlePair_exactlyOneMatchResult() {
        var c = coreTxn("RRN001", BigDecimal.ONE);
        var t = tpTxn("RRN001",  BigDecimal.ONE);

        invokeReconcile(toMapByRrn(List.of(c)), toMapByRrn(List.of(t)), tpis, List.of());

        assertMatched(c);
        assertMatched(t);
        assertEquals(t.getUniqueRef(), c.getCorrespondingRef());
        assertEquals(c.getUniqueRef(), t.getCorrespondingRef());
    }

    @Test
    @DisplayName("13. varianceTracking.trackPerGl called once per GL")
    void varianceTracking_trackPerGlCalledOncePerGl() {
        var c = coreTxn("RRN001", BigDecimal.ONE);
        var t = tpTxn("RRN001",  BigDecimal.ONE);
        var gl2 = buildGl(2L, "GL2", BigDecimal.ZERO);

        invokeReconcile(
                defaultModuleType, List.of(defaultGl, gl2),
                toMapByRrn(List.of(c)), toMapByRrn(List.of(t)),
                List.of(), List.of(),
                tpis, List.of(),
                new java.util.Date(), rrnKeyFn(), rrnKeyFn(), Collections.emptyList()
        );

        // reconcile() calls varianceTracking.trackPerGl(gl) for each GL in the list
        org.mockito.Mockito.verify(varianceTracking, org.mockito.Mockito.times(2))
                .trackPerGl(org.mockito.ArgumentMatchers.any());
    }
}