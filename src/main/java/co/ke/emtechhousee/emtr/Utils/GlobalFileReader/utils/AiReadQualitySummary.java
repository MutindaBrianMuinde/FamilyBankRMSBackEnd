package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.utils;

/**
 * Read-quality summary produced by the AI read path and surfaced on the preview response.
 * {@code needsReview} is true when the read could not be fully verified: a chunk was accepted
 * even though its row count kept disagreeing with the pixels, rows were quarantined, or the
 * running balance chain did not reconcile. It never changes the row data — it tells the operator
 * the read must be checked before the result is trusted.
 */
public record AiReadQualitySummary(boolean needsReview, int uncertainChunks, int quarantinedRows,
                                   int balanceBreaks, String note) {

    public static AiReadQualitySummary clean() {
        return new AiReadQualitySummary(false, 0, 0, 0, null);
    }
}
