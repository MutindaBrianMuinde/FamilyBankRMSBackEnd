package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.services;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The model transcribes the file's printed cells; the saved config maps only some of them. These
 * tests pin the rule that wider answers are mapped onto the saved source positions (the config's
 * own indexes) and every unmapped printed cell is ignored, instead of failing the whole read.
 */
class GfrAiWideRowMappingTests {

    private static final GfrAiReadService SERVICE = new GfrAiReadService(null, new ObjectMapper());

    private static GfrAiReadService.ColumnSpec spec(int index, String name) {
        return new GfrAiReadService.ColumnSpec(index, name, "text");
    }

    private static GfrAiReadService.ColumnSpec spec(int index, String name, String type) {
        return new GfrAiReadService.ColumnSpec(index, name, type);
    }

    private static List<List<String>> rows(String... jsonRows) {
        return java.util.Arrays.stream(jsonRows).map(GfrAiWideRowMappingTests::cells).toList();
    }

    private static List<String> cells(String jsonRow) {
        List<String> out = new ArrayList<>();
        for (String cell : jsonRow.split("\\|", -1)) out.add(cell);
        return out;
    }

    private static String json(List<List<String>> rows) {
        StringBuilder sb = new StringBuilder("{\"rows\":[");
        for (int r = 0; r < rows.size(); r++) {
            if (r > 0) sb.append(',');
            sb.append('[');
            for (int c = 0; c < rows.get(r).size(); c++) {
                if (c > 0) sb.append(',');
                sb.append('"').append(rows.get(r).get(c)).append('"');
            }
            sb.append(']');
        }
        return sb.append("]}").toString();
    }

    @Test
    void printedCellsAreMappedBySavedSourcePositionAndUnmappedOnesAreIgnored() {
        List<GfrAiReadService.ColumnSpec> cols = List.of(
                spec(0, "account"), spec(2, "tranDate", "date"), spec(5, "amount", "amount"));
        GfrAiReadService.ParseResult pr = SERVICE.parseRows(json(rows(
                "ACC1|x1|2026-01-05|x3|x4|695|x6",
                "ACC2|x1|2026-01-06|x3|x4|695|x6")), cols, "stop");

        assertTrue(pr.complete());
        assertEquals(0, pr.malformed());
        assertEquals(List.of("ACC1", "2026-01-05", "695"), pr.rows().get(0));
        assertEquals(List.of("ACC2", "2026-01-06", "695"), pr.rows().get(1));
    }

    @Test
    void printedCellsBeyondTheLastSavedPositionAreIgnored() {
        List<GfrAiReadService.ColumnSpec> cols = List.of(spec(0, "a"), spec(1, "b"));
        GfrAiReadService.ParseResult pr = SERVICE.parseRows(json(rows(
                "r0|r1|extra|more|tail",
                "s0|s1|extra|more|tail")), cols, "stop");

        assertTrue(pr.complete());
        assertEquals(List.of("r0", "r1"), pr.rows().get(0));
        assertEquals(List.of("s0", "s1"), pr.rows().get(1));
    }

    @Test
    void rowsTooShortToFillASavedPositionStayMalformed() {
        List<GfrAiReadService.ColumnSpec> cols = List.of(spec(0, "a"), spec(3, "d"));
        GfrAiReadService.ParseResult pr = SERVICE.parseRows(json(rows(
                "r0|r1|r2",
                "s0|s1|s2")), cols, "stop");

        assertFalse(pr.complete());
        assertEquals(2, pr.malformed());
        assertTrue(pr.rows().isEmpty());
    }

    @Test
    void raggedTrailingCellsArePaddedWithoutShiftingValues() {
        List<GfrAiReadService.ColumnSpec> cols = List.of(spec(0, "a"), spec(1, "b"));
        GfrAiReadService.ParseResult pr = SERVICE.parseRows(json(rows(
                "r0|r1|extra|more",
                "s0|s1|extra")), cols, "stop");

        assertTrue(pr.complete());
        assertEquals(2, pr.rows().size());
        assertEquals(List.of("r0", "r1"), pr.rows().get(0));
        assertEquals(List.of("s0", "s1"), pr.rows().get(1));
    }

    @Test
    void widerAnswerHeaderRowNamesTheSavedColumns() {
        List<GfrAiReadService.ColumnSpec> cols = List.of(
                spec(5, "tranDate", "date"), spec(6, "debitAmount", "amount"));
        List<List<String>> wide = rows(
                "H0|H1|H2|H3|H4|TRAN DATE|DEBIT AMOUNT|H7",
                "v0|v1|v2|v3|v4|2026-01-05|100.00|v7",
                "v0|v1|v2|v3|v4|2026-01-06|200.00|v7");

        List<List<String>> mapped = SERVICE.alignWideRows(wide, cols);

        assertEquals(2, mapped.size());
        assertEquals(List.of("2026-01-05", "100.00"), mapped.get(0));
        assertEquals(List.of("2026-01-06", "200.00"), mapped.get(1));
    }

    @Test
    void oneCellTooWideWithContiguousIndexesKeepsTheTypeTestedDrop() {
        List<GfrAiReadService.ColumnSpec> cols = List.of(
                spec(0, "tranDate", "date"), spec(1, "debitAmount", "amount"),
                spec(2, "creditAmount", "amount"));
        List<List<String>> wide = rows(
                "2026-01-05|PAID|100.00|0.00",
                "2026-01-06|PAID|200.00|0.00");

        List<List<String>> mapped = SERVICE.alignWideRows(wide, cols);

        assertEquals(List.of("2026-01-05", "100.00", "0.00"), mapped.get(0));
        assertEquals(List.of("2026-01-06", "200.00", "0.00"), mapped.get(1));
    }

    @Test
    void expectedCellsFollowsTheHighestSavedSourceIndex() {
        assertEquals(4, GfrAiReadService.expectedCells(List.of(
                spec(0, "a"), spec(1, "b"), spec(2, "c"), spec(3, "d"))));
        assertEquals(21, GfrAiReadService.expectedCells(List.of(
                spec(0, "a"), spec(3, "b"), spec(10, "c"), spec(20, "d"))));
        assertEquals(1, GfrAiReadService.expectedCells(List.of(spec(0, "a"))));
    }

    /**
     * The exact shape that failed a live read: the table prints 21 cells, the config maps 16 of
     * them at spaced-out printed positions. The read must keep the 16 mapped cells and drop the
     * five unmapped printed cells instead of rejecting the row as the wrong width.
     */
    @Test
    void liveReadOfTwentyOnePrintedCellsKeepsOnlyTheSixteenMappedPositions() {
        List<GfrAiReadService.ColumnSpec> cols = List.of(
                spec(0, "account"), spec(1, "branch"), spec(2, "ref"), spec(3, "ref2"),
                spec(4, "postDate"), spec(5, "tranDate"), spec(6, "narration"),
                spec(7, "account2"), spec(11, "valueDate"), spec(12, "tranId"),
                spec(13, "tranType"), spec(14, "rateDate"), spec(15, "currency"),
                spec(17, "drAmount", "amount"), spec(18, "crAmount", "amount"),
                spec(20, "runningBalance", "amount"));
        GfrAiReadService.ParseResult pr = SERVICE.parseRows(json(rows(
                "L50210056|0|26598017141|1.55726E+12|05/06/2026|05/06/2026|NDUNGU|L50210056|"
                        + "|||05/06/2026|L50210056|Credit Voucher|02/06|USD|1.46E+09|695|0|-51032.8|-53812.8",
                "L50210056|0|26598017142|1.55726E+12|05/06/2026|05/06/2026|NDUNGU|L50210056|"
                        + "|||05/06/2026|L50210056|Credit Voucher|02/06|USD|1.48E+09|695|0|-51032.8|-55202.8")),
                cols, "stop");

        assertTrue(pr.complete());
        assertEquals(2, pr.rows().size());
        List<String> mapped = pr.rows().get(0);
        // One cell per saved column, in saved order; printed cells 8, 9, 10, 16 and 19 have no
        // saved column and are ignored.
        assertEquals(cols.size(), mapped.size());
        assertEquals("L50210056", mapped.get(0));
        assertEquals("NDUNGU", mapped.get(6));
        assertEquals("05/06/2026", mapped.get(8));   // saved index 11 — valueDate
        assertEquals("L50210056", mapped.get(9));    // saved index 12 — tranId
        assertEquals("Credit Voucher", mapped.get(10));
        assertEquals("USD", mapped.get(12));         // saved index 15 — currency
        assertEquals("695", mapped.get(13));         // saved index 17 — drAmount
        assertEquals("-53812.8", mapped.get(15));    // saved index 20 — runningBalance
        assertEquals("-55202.8", pr.rows().get(1).get(15));
    }

    @Test
    void aSinglePrintedRowAtTheEndOfAChunkIsStillMapped() {
        List<GfrAiReadService.ColumnSpec> cols = List.of(
                spec(0, "account"), spec(3, "tranDate", "date"), spec(5, "amount", "amount"));
        GfrAiReadService.ParseResult pr = SERVICE.parseRows(json(rows(
                "ACC1|x1|x2|2026-01-05|x4|695|tail")), cols, "stop");

        assertTrue(pr.complete());
        assertEquals(List.of("ACC1", "2026-01-05", "695"), pr.rows().get(0));
    }

    @Test
    void promptAsksForThePrintedRowWhenTheConfigMapsGaps() {
        String gap = SERVICE.columnInstructions(List.of(
                spec(0, "account"), spec(17, "drAmount", "amount"), spec(20, "runningBalance", "amount")));
        assertTrue(gap.contains("at least 21 cells"));
        assertTrue(gap.contains("printed cell 17 → drAmount — amount"));

        String contiguous = SERVICE.columnInstructions(List.of(
                spec(0, "a"), spec(1, "b"), spec(2, "c")));
        assertTrue(contiguous.contains("exactly 3 cells, in this order"));
    }
}
