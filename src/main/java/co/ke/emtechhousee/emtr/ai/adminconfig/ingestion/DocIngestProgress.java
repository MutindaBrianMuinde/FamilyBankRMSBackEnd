package co.ke.emtechhousee.emtr.ai.adminconfig.ingestion;

import lombok.Data;

/**
 * Live progress for a single document within a bulk-upload ingestion job.
 * Serialized straight to the client for the per-document progress UI.
 */
@Data
public class DocIngestProgress {

    /** QUEUED | PARSING | EMBEDDING | COMMITTED | FAILED | UNSUPPORTED */
    private volatile String status = "QUEUED";

    private final String fileName;
    /** The corpus this file targets (PRODUCT | CLIENT). Chosen per-row in the UI. */
    private final String source;
    /** Document classification (user_guide | technical). Used for retrieval filtering. */
    private final String docType;
    private volatile String docId;
    private volatile int chunksTotal = 0;
    private volatile int chunksDone = 0;
    private volatile String message = "";

    public DocIngestProgress(String fileName, String source, String docType) {
        this.fileName = fileName;
        this.source = source;
        this.docType = docType;
    }

    public int getPercent() {
        if (chunksTotal <= 0) return "COMMITTED".equals(status) ? 100 : 0;
        return (int) Math.round((chunksDone * 100.0) / chunksTotal);
    }
}
