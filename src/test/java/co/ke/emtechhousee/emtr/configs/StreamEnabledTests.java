package co.ke.emtechhousee.emtr.configs;

import co.ke.emtechhousee.emtr.base.ReconEngineBaseTests;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.Operator;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;


import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * Tests all TPI operators — both via index path and stream fallback.
 *
 * EQUALS uses an index (HashMap lookup → O(1)).
 * All other operators (CONTAINS, NOT_EQUALS, EMPTY, NOT_EMPTY etc.) use the stream fallback
 * when the index returns null candidates. isStreamEnabled=true enables that fallback.
 */
@ExtendWith(MockitoExtension.class)
@TestMethodOrder(MethodOrderer.DisplayName.class)
class StreamEnabledTests extends ReconEngineBaseTests {

    @BeforeEach
    void enableStream() {
        when(preprocessingConfigurationsRepository
                .existsByModuleType_IdAndActiveTrueAndEngageValueStreamingTrue(any()))
                .thenReturn(true);
    }


    @Test
    @DisplayName("1. EQUALS — exact RRN match")
    void equals_exactMatch() {
        var c = coreTxn("RRN001", BigDecimal.ONE);
        var t = tpTxn("RRN001",  BigDecimal.ONE);
        var tpis = List.of(tpi("rrn", "rrn", Operator.EQUALS));

        invokeReconcile(toMapByRrn(List.of(c)), toMapByRrn(List.of(t)), tpis, List.of());

        assertMatched(c);
        assertMatched(t);
    }

    @Test
    @DisplayName("2. EQUALS — case-sensitive, RRN001 != rrn001")
    void equals_caseSensitive_noMatch() {
        var c = coreTxn("RRN001", BigDecimal.ONE);
        var t = tpTxn("rrn001",  BigDecimal.ONE); // lowercase
        var tpis = List.of(tpi("rrn", "rrn", Operator.EQUALS));

        invokeReconcile(toMapByRrn(List.of(c)), toMapByRrn(List.of(t)), tpis, List.of());

        assertNotMatched(c);
    }



    @Test
    @DisplayName("3. NOT_EQUALS — values differ, matched")
    void notEquals_valuesDiffer_matched() {
        var c = coreTxn("RRN001", BigDecimal.ONE, "C");
        var t = tpTxn("RRN001",  BigDecimal.ONE, "D"); // different tranType
        var tpis = List.of(tpi("tranType", "tranType", Operator.NOT_EQUALS));

        invokeReconcile(toMapByRrn(List.of(c)), toMapByRrn(List.of(t)), tpis, List.of());

        assertMatched(c);
    }

    @Test
    @DisplayName("4. NOT_EQUALS — values same, not matched")
    void notEquals_valuesSame_notMatched() {
        var c = coreTxn("RRN001", BigDecimal.ONE, "C");
        var t = tpTxn("RRN001",  BigDecimal.ONE, "C"); // same tranType
        var tpis = List.of(tpi("tranType", "tranType", Operator.NOT_EQUALS));

        invokeReconcile(toMapByRrn(List.of(c)), toMapByRrn(List.of(t)), tpis, List.of());

        assertNotMatched(c);
    }

    @Test
    @DisplayName("5. CONTAINS — core remarks contains TP value, matched")
    void contains_coreContainsTp_matched() {
        var c = coreTxn("RRN001", BigDecimal.ONE);
        c.setTranRemarks("MPESA-PAYMENT-12345");
        var t = tpTxn("T-001", BigDecimal.ONE);
        t.setTranRemarks("12345");
        var tpis = List.of(tpi("tranRemarks", "tranRemarks", Operator.CONTAINS));

        var uniqueTp = toMapByRrn(List.of(t)); // keyed by t's RRN
        uniqueTp.put("T-001", t);

        invokeReconcile(toMapByRrn(List.of(c)), uniqueTp, tpis, List.of());

        assertMatched(c);
    }

    @Test
    @DisplayName("6. CONTAINS — no overlap in remarks, not matched")
    void contains_noOverlap_notMatched() {
        var c = coreTxn("RRN001", BigDecimal.ONE);
        c.setTranRemarks("ALPHA");
        var t = tpTxn("T-001", BigDecimal.ONE);
        t.setTranRemarks("BETA");
        var tpis = List.of(tpi("tranRemarks", "tranRemarks", Operator.CONTAINS));

        var uniqueTp = new java.util.concurrent.ConcurrentHashMap<String, Transactions>();
        uniqueTp.put("T-001", t);

        invokeReconcile(toMapByRrn(List.of(c)), uniqueTp, tpis, List.of());

        assertNotMatched(c);
    }



    @Test
    @DisplayName("7. NOT_CONTAINS — values don't overlap, matched")
    void notContains_noOverlap_matched() {
        var c = coreTxn("RRN001", BigDecimal.ONE);
        c.setTranRemarks("ALPHA");
        var t = tpTxn("T-001", BigDecimal.ONE);
        t.setTranRemarks("BETA");
        var tpis = List.of(tpi("tranRemarks", "tranRemarks", Operator.NOT_CONTAINS));

        var uniqueTp = new java.util.concurrent.ConcurrentHashMap<String, Transactions>();
        uniqueTp.put("T-001", t);

        invokeReconcile(toMapByRrn(List.of(c)), uniqueTp, tpis, List.of());

        assertMatched(c);
    }

    @Test
    @DisplayName("8. NOT_CONTAINS — values overlap, not matched")
    void notContains_overlap_notMatched() {
        var c = coreTxn("RRN001", BigDecimal.ONE);
        c.setTranRemarks("MPESA-12345");
        var t = tpTxn("T-001", BigDecimal.ONE);
        t.setTranRemarks("12345"); // contained in core
        var tpis = List.of(tpi("tranRemarks", "tranRemarks", Operator.NOT_CONTAINS));

        var uniqueTp = new java.util.concurrent.ConcurrentHashMap<String, Transactions>();
        uniqueTp.put("T-001", t);

        invokeReconcile(toMapByRrn(List.of(c)), uniqueTp, tpis, List.of());

        assertNotMatched(c);
    }


    @Test
    @DisplayName("9. EMPTY — both null remarks, matched")
    void empty_bothNull_matched() {
        var c = coreTxn("RRN001", BigDecimal.ONE);
        c.setTranRemarks(null);
        var t = tpTxn("T-001", BigDecimal.ONE);
        t.setTranRemarks(null);
        var tpis = List.of(tpi("tranRemarks", "tranRemarks", Operator.EMPTY));

        var uniqueTp = new java.util.concurrent.ConcurrentHashMap<String, Transactions>();
        uniqueTp.put("T-001", t);

        invokeReconcile(toMapByRrn(List.of(c)), uniqueTp, tpis, List.of());

        assertMatched(c);
    }

    @Test
    @DisplayName("10. EMPTY — one side populated, not matched")
    void empty_oneSidePopulated_notMatched() {
        var c = coreTxn("RRN001", BigDecimal.ONE);
        c.setTranRemarks("SOMETHING");
        var t = tpTxn("T-001", BigDecimal.ONE);
        t.setTranRemarks(null);
        var tpis = List.of(tpi("tranRemarks", "tranRemarks", Operator.EMPTY));

        var uniqueTp = new java.util.concurrent.ConcurrentHashMap<String, Transactions>();
        uniqueTp.put("T-001", t);

        invokeReconcile(toMapByRrn(List.of(c)), uniqueTp, tpis, List.of());

        assertNotMatched(c);
    }


    @Test
    @DisplayName("11. NOT_EMPTY — both have values, matched")
    void notEmpty_bothPopulated_matched() {
        var c = coreTxn("RRN001", BigDecimal.ONE);
        c.setTranRemarks("VALUE_A");
        var t = tpTxn("T-001", BigDecimal.ONE);
        t.setTranRemarks("VALUE_B");
        var tpis = List.of(tpi("tranRemarks", "tranRemarks", Operator.NOT_EMPTY));

        var uniqueTp = new java.util.concurrent.ConcurrentHashMap<String, Transactions>();
        uniqueTp.put("T-001", t);

        invokeReconcile(toMapByRrn(List.of(c)), uniqueTp, tpis, List.of());

        assertMatched(c);
    }

    @Test
    @DisplayName("12. NOT_EMPTY — one side null, not matched")
    void notEmpty_oneSideNull_notMatched() {
        var c = coreTxn("RRN001", BigDecimal.ONE);
        c.setTranRemarks(null);
        var t = tpTxn("T-001", BigDecimal.ONE);
        t.setTranRemarks("VALUE_B");
        var tpis = List.of(tpi("tranRemarks", "tranRemarks", Operator.NOT_EMPTY));

        var uniqueTp = new java.util.concurrent.ConcurrentHashMap<String, Transactions>();
        uniqueTp.put("T-001", t);

        invokeReconcile(toMapByRrn(List.of(c)), uniqueTp, tpis, List.of());

        assertNotMatched(c);
    }
}