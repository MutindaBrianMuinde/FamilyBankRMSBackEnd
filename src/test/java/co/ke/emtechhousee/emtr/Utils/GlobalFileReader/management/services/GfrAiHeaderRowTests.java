package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.services;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GfrAiHeaderRowTests {

    private static List<GfrAiReadService.ColumnSpec> transactionColumns() {
        return List.of(
                new GfrAiReadService.ColumnSpec(0, "tranDate", "date"),
                new GfrAiReadService.ColumnSpec(1, "debitAmount", "amount"),
                new GfrAiReadService.ColumnSpec(2, "creditAmount", "amount"),
                new GfrAiReadService.ColumnSpec(3, "runningBalance", "amount"));
    }

    @Test
    void exactHeaderRowIsDropped() {
        List<String> row = List.of("tranDate", "debitAmount", "creditAmount", "runningBalance");
        assertTrue(GfrAiReadService.isHeaderRow(row, transactionColumns()));
    }

    @Test
    void nearMatchHeaderRowIsDropped() {
        // Printed headings, not the saved names: case, spacing and an abbreviated word differ.
        List<String> row = List.of("DATE", "Debit", "CREDIT", "Running Balance");
        assertTrue(GfrAiReadService.isHeaderRow(row, transactionColumns()));
    }

    @Test
    void headerRowWithSpelledOutHeadingIsDropped() {
        List<String> row = List.of("Transaction Date", "Debit Amount", "Credit Amount", "Balance");
        assertTrue(GfrAiReadService.isHeaderRow(row, transactionColumns()));
    }

    @Test
    void singleMatchingCellIsNotAHeaderRow() {
        // One heading-like cell (e.g. a stray caption) must not make a data row disappear.
        List<String> row = List.of("Date", "1,500.00", "0.00", "155,230.00");
        assertFalse(GfrAiReadService.isHeaderRow(row, transactionColumns()));
    }

    @Test
    void transactionRowWithColumnTokensIsNotAHeaderRow() {
        // Real values, with column-name words appearing inside a description cell.
        List<String> row = List.of("2026-01-05", "DATE ADJUSTED 2026-01-03", "0.00", "155,230.00");
        assertFalse(GfrAiReadService.isHeaderRow(row, transactionColumns()));
    }

    @Test
    void transactionRowWithDescriptionThatIsOneTokenIsNotAHeaderRow() {
        // A description that happens to be a column word must not count against its own column.
        List<GfrAiReadService.ColumnSpec> cols = List.of(
                new GfrAiReadService.ColumnSpec(0, "tranDate", "date"),
                new GfrAiReadService.ColumnSpec(1, "tranRef", "text"),
                new GfrAiReadService.ColumnSpec(2, "creditAmount", "amount"),
                new GfrAiReadService.ColumnSpec(3, "runningBalance", "amount"),
                new GfrAiReadService.ColumnSpec(4, "narration", "text"));
        List<String> row = List.of("2026-01-05", "REF-8891", "12,000.00", "143,230.00", "Balance");
        assertFalse(GfrAiReadService.isHeaderRow(row, cols));
    }

    @Test
    void shortNamesDoNotFuzzMatch() {
        assertFalse(GfrAiSupport.nameMatch("id", "bankId"));
        assertFalse(GfrAiSupport.nameMatch("Ref", "referenceNumber"));
    }

    // ------------------------------------------- second naming convention (ledger layout)

    private static List<GfrAiReadService.ColumnSpec> ledgerColumns() {
        return List.of(
                new GfrAiReadService.ColumnSpec(0, "postingDate", "date"),
                new GfrAiReadService.ColumnSpec(1, "withdrawalAmount", "amount"),
                new GfrAiReadService.ColumnSpec(2, "depositAmount", "amount"),
                new GfrAiReadService.ColumnSpec(3, "ledgerBalance", "balance"));
    }

    @Test
    void nearMatchHeaderRowIsDroppedForASecondNamingConvention() {
        List<String> row = List.of("Posting Date", "Withdrawal", "Deposit", "Ledger Balance");
        assertTrue(GfrAiReadService.isHeaderRow(row, ledgerColumns()));
    }

    @Test
    void ledgerTransactionRowIsNotAHeaderRow() {
        List<String> row = List.of("2026-02-01", "ATM withdrawal fee", "0.00", "12,000.00");
        assertFalse(GfrAiReadService.isHeaderRow(row, ledgerColumns()));
    }

    @Test
    void singleMatchingCellInLedgerLayoutIsNotAHeaderRow() {
        List<String> row = List.of("Posting Date", "0.00", "0.00", "12,000.00");
        assertFalse(GfrAiReadService.isHeaderRow(row, ledgerColumns()));
    }

    // ------------------------------------------- third naming convention (single amount)

    @Test
    void headerRowIsDroppedWithASingleAmountColumn() {
        List<GfrAiReadService.ColumnSpec> cols = List.of(
                new GfrAiReadService.ColumnSpec(0, "valueDate", "date"),
                new GfrAiReadService.ColumnSpec(1, "netAmount", "amount"),
                new GfrAiReadService.ColumnSpec(2, "closingBalance", "balance"));
        assertTrue(GfrAiReadService.isHeaderRow(List.of("Value Date", "Amount", "Balance"), cols));
        assertFalse(GfrAiReadService.isHeaderRow(
                List.of("2026-03-01", "5,000.00", "50,000.00"), cols));
    }
}
