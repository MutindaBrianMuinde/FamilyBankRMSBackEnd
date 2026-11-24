package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.services;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.utils.AiReadQualitySummary;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GfrAiReadQualityTests {

    // ------------------------------------------------------------- row-count verdict

    @Test
    void rowCountWithinToleranceIsNotFlagged() {
        GfrAiReadService.RowCountVerdict verdict = GfrAiReadService.rowCountVerdict(12, 12, 0);
        assertFalse(verdict.disagrees());
        assertFalse(verdict.acceptUncertain());
    }

    @Test
    void rowCountOutsideToleranceAsksOnceMore() {
        GfrAiReadService.RowCountVerdict verdict = GfrAiReadService.rowCountVerdict(5, 12, 0);
        assertTrue(verdict.disagrees());
        assertFalse(verdict.acceptUncertain());
    }

    @Test
    void retryThatStillDisagreesIsAcceptedAsUncertain() {
        // First answer: 5 rows where the band prints ~12 -> re-ask.
        GfrAiReadService.RowCountVerdict first = GfrAiReadService.rowCountVerdict(5, 12, 0);
        assertTrue(first.disagrees());
        assertFalse(first.acceptUncertain());

        // Second answer still disagrees: accepted, but the chunk must be flagged.
        GfrAiReadService.RowCountVerdict second = GfrAiReadService.rowCountVerdict(6, 12, 1);
        assertTrue(second.disagrees());
        assertTrue(second.acceptUncertain());

        GfrAiReadService.ReadQuality quality = new GfrAiReadService.ReadQuality();
        quality.uncertainRowCount("page 1 band 2/2", 12, 6);

        AiReadQualitySummary summary = quality.summary();
        assertTrue(summary.needsReview());
        assertEquals(1, summary.uncertainChunks());
        assertTrue(summary.note().contains("page 1 band 2/2"));
        assertTrue(summary.note().contains("12"));
        assertTrue(summary.note().contains("6"));
    }

    @Test
    void cleanReadReportsCleanSummary() {
        AiReadQualitySummary summary = new GfrAiReadService.ReadQuality().summary();
        assertFalse(summary.needsReview());
        assertEquals(0, summary.uncertainChunks());
        assertNull(summary.note());
    }

    @Test
    void quarantinedRowIsSurfaced() {
        GfrAiReadService.ReadQuality quality = new GfrAiReadService.ReadQuality();
        quality.quarantined(2);
        AiReadQualitySummary summary = quality.summary();
        assertTrue(summary.needsReview());
        assertEquals(2, summary.quarantinedRows());
    }

    @Test
    void balanceBreaksAreSurfaced() {
        GfrAiReadService.ReadQuality quality = new GfrAiReadService.ReadQuality();
        quality.balanceBreaks(3, "rows 4->5: balance 100.00 -> 150.00 moved 50.00");
        AiReadQualitySummary summary = quality.summary();
        assertTrue(summary.needsReview());
        assertEquals(3, summary.balanceBreaks());
        assertTrue(summary.note().contains("balance"));
    }

    // -------------------------------------------------------- balance chain validator

    private static List<GfrAiReadService.ColumnSpec> dualAmountColumns() {
        return List.of(
                new GfrAiReadService.ColumnSpec(0, "tranDate", "date"),
                new GfrAiReadService.ColumnSpec(1, "debitAmount", "amount"),
                new GfrAiReadService.ColumnSpec(2, "creditAmount", "amount"),
                new GfrAiReadService.ColumnSpec(3, "runningBalance", "balance"));
    }

    private static List<GfrAiReadService.ColumnSpec> signedAmountColumns() {
        return List.of(
                new GfrAiReadService.ColumnSpec(0, "tranDate", "date"),
                new GfrAiReadService.ColumnSpec(1, "amount", "amount"),
                new GfrAiReadService.ColumnSpec(2, "runningBalance", "balance"));
    }

    @Test
    void ascendingDualColumnChainReconciles() {
        List<List<String>> rows = List.of(
                List.of("2026-01-01", "", "1,000.00", "1,000.00"),
                List.of("2026-01-02", "500.00", "", "500.00"),
                List.of("2026-01-03", "", "200.00", "700.00"));
        BalanceReconciliationValidator.Result result =
                BalanceReconciliationValidator.validate(rows, dualAmountColumns());
        assertEquals(2, result.checkedPairs());
        assertEquals(0, result.breaks());
    }

    @Test
    void descendingSignedChainReconciles() {
        // Newest first: each movement belongs to the upper row of a pair.
        List<List<String>> rows = List.of(
                List.of("2026-01-03", "-200.00", "700.00"),
                List.of("2026-01-02", "500.00", "900.00"),
                List.of("2026-01-01", "", "400.00"));
        BalanceReconciliationValidator.Result result =
                BalanceReconciliationValidator.validate(rows, signedAmountColumns());
        assertEquals(2, result.checkedPairs());
        assertEquals(0, result.breaks());
    }

    @Test
    void brokenChainIsReported() {
        List<List<String>> rows = List.of(
                List.of("2026-01-01", "", "1,000.00", "1,000.00"),
                List.of("2026-01-02", "700.00", "", "100.00"));
        BalanceReconciliationValidator.Result result =
                BalanceReconciliationValidator.validate(rows, dualAmountColumns());
        assertEquals(1, result.checkedPairs());
        assertEquals(1, result.breaks());
        assertNotNull(result.example());
    }

    @Test
    void noBalanceColumnSkipsTheCheck() {
        List<GfrAiReadService.ColumnSpec> cols = List.of(
                new GfrAiReadService.ColumnSpec(0, "tranDate", "date"),
                new GfrAiReadService.ColumnSpec(1, "amount", "amount"));
        List<List<String>> rows = List.of(
                List.of("2026-01-01", "100.00"),
                List.of("2026-01-02", "200.00"));
        BalanceReconciliationValidator.Result result =
                BalanceReconciliationValidator.validate(rows, cols);
        assertEquals(0, result.checkedPairs());
        assertEquals(0, result.breaks());
    }

    @Test
    void parsesPrintedAmountShapes() {
        assertEquals(new BigDecimal("1234.50"), BalanceReconciliationValidator.parse("KES 1,234.50"));
        assertEquals(new BigDecimal("-500.00"), BalanceReconciliationValidator.parse("(500.00)"));
        assertEquals(new BigDecimal("-200.00"), BalanceReconciliationValidator.parse("-200.00"));
        assertEquals(new BigDecimal("300.00"), BalanceReconciliationValidator.parse("300.00 CR"));
        assertNull(BalanceReconciliationValidator.parse(""));
        assertNull(BalanceReconciliationValidator.parse("N/A"));
    }

    @Test
    void blankAmountsInThePairSkipTheCheck() {
        // No printed amounts on either side of the pair: nothing to verify, so no false flag.
        List<List<String>> rows = List.of(
                List.of("2026-01-01", "", "1,000.00"),
                List.of("2026-01-02", "", "1,040.00"));
        BalanceReconciliationValidator.Result result =
                BalanceReconciliationValidator.validate(rows, signedAmountColumns());
        assertEquals(0, result.checkedPairs());
        assertEquals(0, result.breaks());
    }

    @Test
    void validatorToleratesRoundingNoise() {
        // Balance moved 10.02 while the row prints 10.01 — a 1-cent rounding difference is not a break.
        List<List<String>> rows = Arrays.asList(
                Arrays.asList("2026-01-01", "10.00", "1000.01"),
                Arrays.asList("2026-01-02", "10.01", "1010.03"));
        BalanceReconciliationValidator.Result result =
                BalanceReconciliationValidator.validate(rows, signedAmountColumns());
        assertEquals(0, result.breaks());
    }

    @Test
    void arbitraryColumnNamesAreFoundThroughTheirTypes() {
        // Nothing in these names matches the names used anywhere else in the app.
        List<GfrAiReadService.ColumnSpec> cols = List.of(
                new GfrAiReadService.ColumnSpec(0, "postDate", "date"),
                new GfrAiReadService.ColumnSpec(1, "dr", "amount"),
                new GfrAiReadService.ColumnSpec(2, "cr", "amount"),
                new GfrAiReadService.ColumnSpec(3, "closingBal", "balance"));
        List<List<String>> rows = List.of(
                List.of("2026-01-01", "", "250.00", "1,250.00"),
                List.of("2026-01-02", "250.00", "", "1,000.00"));
        BalanceReconciliationValidator.Result result =
                BalanceReconciliationValidator.validate(rows, cols);
        assertEquals(1, result.checkedPairs());
        assertEquals(0, result.breaks());
    }

    @Test
    void rowsAreReadInConfigOrderEvenWhenTheConfigMapsASubsetOfPrintedColumns() {
        // The read hands the validator one cell per configured column, in config order; the
        // printed positions (0, 3, 7) only appear later, when the row is expanded for output.
        List<GfrAiReadService.ColumnSpec> cols = List.of(
                new GfrAiReadService.ColumnSpec(0, "postDate", "date"),
                new GfrAiReadService.ColumnSpec(3, "netMove", "amount"),
                new GfrAiReadService.ColumnSpec(7, "ledgerBal", "balance"));
        List<List<String>> reconciled = List.of(
                List.of("2026-01-01", "", "1,000.00"),
                List.of("2026-01-02", "300.00", "1,300.00"));
        BalanceReconciliationValidator.Result good =
                BalanceReconciliationValidator.validate(reconciled, cols);
        assertEquals(1, good.checkedPairs());
        assertEquals(0, good.breaks());

        List<List<String>> broken = List.of(
                List.of("2026-01-01", "", "1,000.00"),
                List.of("2026-01-02", "300.00", "1,900.00"));
        BalanceReconciliationValidator.Result bad =
                BalanceReconciliationValidator.validate(broken, cols);
        assertEquals(1, bad.checkedPairs());
        assertEquals(1, bad.breaks());
    }

    @Test
    void aBalanceNamedColumnTypedAsTextIsIgnored() {
        // Index 2 is named like a balance but is a text column; only the balance-typed column
        // may drive the chain, and the text column's numbers must not be taken as movements.
        List<GfrAiReadService.ColumnSpec> cols = List.of(
                new GfrAiReadService.ColumnSpec(0, "tranDate", "date"),
                new GfrAiReadService.ColumnSpec(1, "amount", "amount"),
                new GfrAiReadService.ColumnSpec(2, "runningBalance", "text"),
                new GfrAiReadService.ColumnSpec(3, "closingBal", "balance"));
        List<List<String>> rows = List.of(
                List.of("2026-01-01", "100.00", "999.00", "1,000.00"),
                List.of("2026-01-02", "200.00", "555.00", "1,200.00"));
        BalanceReconciliationValidator.Result result =
                BalanceReconciliationValidator.validate(rows, cols);
        assertEquals(1, result.checkedPairs());
        assertEquals(0, result.breaks());
    }

    @Test
    void aTextTypedBalanceNameIsNoReasonToCheckAnything() {
        List<GfrAiReadService.ColumnSpec> cols = List.of(
                new GfrAiReadService.ColumnSpec(0, "tranDate", "date"),
                new GfrAiReadService.ColumnSpec(1, "amount", "amount"),
                new GfrAiReadService.ColumnSpec(2, "closingBalance", "text"));
        List<List<String>> rows = List.of(
                List.of("2026-01-01", "100.00", "1,000.00"),
                List.of("2026-01-02", "200.00", "1,200.00"));
        BalanceReconciliationValidator.Result result =
                BalanceReconciliationValidator.validate(rows, cols);
        assertEquals(0, result.checkedPairs());
        assertEquals(0, result.breaks());
    }
}
