package co.ke.emtechhousee.emtr.configs;

import co.ke.emtechhousee.emtr.base.ReconEngineBaseTests;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.Operator;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.TransactionPairIdentifier;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;

/**
 * Config: 1 TPI (rrn EQUALS rrn) + MRCs.
 *
 * Tests cover:
 *   - tranType EQUALS rule (non-amount MRC) → RULE MISMATCH on fail
 *   - tranAmount EQUALS with tolerance → AMOUNT MISMATCH on fail
 *   - MRC priority ordering — first failure wins
 *   - TP remains available after rule/tolerance failure
 */
@ExtendWith(MockitoExtension.class)
@TestMethodOrder(MethodOrderer.DisplayName.class)
class OneToOneWithMrcTests extends ReconEngineBaseTests {

    private List<TransactionPairIdentifier> tpis;

    @BeforeEach
    void setup() {
        tpis = List.of(tpi("rrn", "rrn", Operator.EQUALS));
    }



    @Test
    @DisplayName("1. tranType MRC passes — records matched")
    void mrcTranTypePass_recordsMatched() {
        var c = coreTxn("RRN001", new BigDecimal("100.00"), "C");
        var t = tpTxn("RRN001",  new BigDecimal("100.00"), "C");
        var rules = List.of(mrc("tranType", "tranType", Operator.EQUALS, 1));

        invokeReconcile(toMapByRrn(List.of(c)), toMapByRrn(List.of(t)), tpis, rules);

        assertMatched(c);
        assertMatched(t);
    }

    @Test
    @DisplayName("2. tranType MRC fails — core marked RULE MISMATCH")
    void mrcTranTypeMismatch_ruleMismatch() {
        var c = coreTxn("RRN001", new BigDecimal("100.00"), "C");
        var t = tpTxn("RRN001",  new BigDecimal("100.00"), "D"); // different tranType
        var rules = List.of(mrc("tranType", "tranType", Operator.EQUALS, 1));

        invokeReconcile(toMapByRrn(List.of(c)), toMapByRrn(List.of(t)), tpis, rules);

        assertRuleMismatch(c);
    }



    @Test
    @DisplayName("3. Amount exact match, zero tolerance — matched")
    void amountExact_zeroTolerance_matched() {
        var c = coreTxn("RRN001", new BigDecimal("100.00"));
        var t = tpTxn("RRN001",  new BigDecimal("100.00"));
        var rules = List.of(mrcWithTolerance("tranAmount", "tranAmount", Operator.EQUALS, 1, BigDecimal.ZERO));

        invokeReconcile(toMapByRrn(List.of(c)), toMapByRrn(List.of(t)), tpis, rules);

        assertMatched(c);
        assertMatched(t);
    }

    @Test
    @DisplayName("4. Amount differs by 0.01, zero tolerance — AMOUNT MISMATCH")
    void amountDiffers_zeroTolerance_mismatch() {
        var c = coreTxn("RRN001", new BigDecimal("100.00"));
        var t = tpTxn("RRN001",  new BigDecimal("100.01")); // 0.01 over
        var rules = List.of(mrcWithTolerance("tranAmount", "tranAmount", Operator.EQUALS, 1, BigDecimal.ZERO));

        invokeReconcile(toMapByRrn(List.of(c)), toMapByRrn(List.of(t)), tpis, rules);

        assertAmountMismatch(c);
    }

    @Test
    @DisplayName("5. Amount within tolerance band — matched")
    void amountWithinTolerance_matched() {
        var c = coreTxn("RRN001", new BigDecimal("100.00"));
        var t = tpTxn("RRN001",  new BigDecimal("100.50")); // 0.50 difference
        var rules = List.of(mrcWithTolerance("tranAmount", "tranAmount", Operator.EQUALS, 1, new BigDecimal("1.00")));

        invokeReconcile(toMapByRrn(List.of(c)), toMapByRrn(List.of(t)), tpis, rules);

        assertMatched(c);
    }

    @Test
    @DisplayName("6. Amount exceeds tolerance — AMOUNT MISMATCH")
    void amountExceedsTolerance_mismatch() {
        var c = coreTxn("RRN001", new BigDecimal("100.00"));
        var t = tpTxn("RRN001",  new BigDecimal("101.50")); // 1.50 difference
        var rules = List.of(mrcWithTolerance("tranAmount", "tranAmount", Operator.EQUALS, 1, new BigDecimal("1.00")));

        invokeReconcile(toMapByRrn(List.of(c)), toMapByRrn(List.of(t)), tpis, rules);

        assertAmountMismatch(c);
    }

    @Test
    @DisplayName("7. Amount exactly at tolerance boundary — matched")
    void amountAtBoundary_matched() {
        var c = coreTxn("RRN001", new BigDecimal("100.00"));
        var t = tpTxn("RRN001",  new BigDecimal("101.00")); // exactly 1.00 difference
        var rules = List.of(mrcWithTolerance("tranAmount", "tranAmount", Operator.EQUALS, 1, new BigDecimal("1.00")));

        invokeReconcile(toMapByRrn(List.of(c)), toMapByRrn(List.of(t)), tpis, rules);

        assertMatched(c);
    }



    @Test
    @DisplayName("8. Both MRCs pass — matched")
    void bothMrcsPass_matched() {
        var c = coreTxn("RRN001", new BigDecimal("100.00"), "C");
        var t = tpTxn("RRN001",  new BigDecimal("100.00"), "C");
        var rules = List.of(
                mrc("tranType", "tranType", Operator.EQUALS, 1),
                mrcWithTolerance("tranAmount", "tranAmount", Operator.EQUALS, 2, BigDecimal.ZERO)
        );

        invokeReconcile(toMapByRrn(List.of(c)), toMapByRrn(List.of(t)), tpis, rules);

        assertMatched(c);
        assertMatched(t);
    }

    @Test
    @DisplayName("9. Priority-1 MRC (tranType) fails — RULE MISMATCH, priority-2 never evaluated")
    void priority1Fails_ruleMismatch_priority2NotEvaluated() {
        // Both tranType and amount fail — but tranType (priority 1) should surface
        var c = coreTxn("RRN001", new BigDecimal("100.00"), "C");
        var t = tpTxn("RRN001",  new BigDecimal("999.00"), "D");
        var rules = List.of(
                mrc("tranType", "tranType", Operator.EQUALS, 1),       // fails first
                mrcWithTolerance("tranAmount", "tranAmount", Operator.EQUALS, 2, BigDecimal.ZERO) // would also fail
        );

        invokeReconcile(toMapByRrn(List.of(c)), toMapByRrn(List.of(t)), tpis, rules);


        assertRuleMismatch(c);
    }

    @Test
    @DisplayName("10. Priority-1 MRC passes, priority-2 (amount) fails — AMOUNT MISMATCH")
    void priority1Passes_priority2Fails_amountMismatch() {
        var c = coreTxn("RRN001", new BigDecimal("100.00"), "C");
        var t = tpTxn("RRN001",  new BigDecimal("999.00"), "C"); // tranType matches, amount fails
        var rules = List.of(
                mrc("tranType", "tranType", Operator.EQUALS, 1),
                mrcWithTolerance("tranAmount", "tranAmount", Operator.EQUALS, 2, BigDecimal.ZERO)
        );

        invokeReconcile(toMapByRrn(List.of(c)), toMapByRrn(List.of(t)), tpis, rules);

        assertAmountMismatch(c);
    }



    @Test
    @DisplayName("11. Rule mismatch — TP consumed and NOT available for next core (known single-pairer behavior)")
    void ruleMismatch_tpConsumedByFirstCore_notAvailableForSecond() {
        // This test documents the known behavior of processWithSinglePairer:
        // TP is removed from pool BEFORE rule check — if rule fails, TP is lost.
        //
        // c1 (tranType=C) pairs with t1 by RRN, but fails tranType rule (t1 has tranType=D).
        // t1 is already removed from pool. c2 (tranType=D) would match t1 — but can't.
        //
        // This is the documented bug — tracked in PENDING backlog.
        // When multiPairerResolution=true this is fixed (see MultiPairerResolutionTest).

        var c1 = coreTxn("RRN001", new BigDecimal("100.00"), "C"); // wrong tranType for t1
        var c2 = coreTxn("RRN001", new BigDecimal("100.00"), "D"); // correct tranType for t1
        var t1 = tpTxn("RRN001",  new BigDecimal("100.00"), "D");

        // Force different keys so both c1 and c2 are in uniqueCore
        var uniqueCore = new java.util.concurrent.ConcurrentHashMap<String, Transactions>();
        uniqueCore.put("RRN001-A", c1);
        uniqueCore.put("RRN001-B", c2);

        var rules = List.of(mrc("tranType", "tranType", Operator.EQUALS, 1));

        invokeReconcile(uniqueCore, toMapByRrn(List.of(t1)), tpis, rules);

        // c1 fails rule — t1 consumed. c2 can't match. Both unmatched.
        assertRuleMismatch(c1);
        // c2 gets PAIRING FAILED because t1 is already gone
        assertNotMatched(c2);
    }
}
