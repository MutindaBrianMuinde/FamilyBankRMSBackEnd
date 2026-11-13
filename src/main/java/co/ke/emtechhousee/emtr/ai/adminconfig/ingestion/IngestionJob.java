package co.ke.emtechhousee.emtr.ai.adminconfig.ingestion;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Live state of one bulk-upload ingestion run. Held in memory by
 * {@link IngestionJobService} and polled by the admin UI for live progress.
 */
@Data
public class IngestionJob {

    private final String jobId;
    private final String source;                 // PRODUCT | CLIENT
    private final LocalDateTime startedAt = LocalDateTime.now();

    /** RUNNING | COMPLETED | COMPLETED_WITH_ERRORS | FAILED */
    private volatile String status = "RUNNING";

    private final List<DocIngestProgress> documents;

    public IngestionJob(String jobId, String source, List<DocIngestProgress> documents) {
        this.jobId = jobId;
        this.source = source;
        this.documents = documents;
    }

    public int getFilesTotal() {
        return documents.size();
    }

    public int getFilesDone() {
        return (int) documents.stream()
                .filter(d -> "COMMITTED".equals(d.getStatus()) || "FAILED".equals(d.getStatus()) || "UNSUPPORTED".equals(d.getStatus()))
                .count();
    }

    public int getChunksTotal() {
        return documents.stream().mapToInt(DocIngestProgress::getChunksTotal).sum();
    }

    public int getChunksDone() {
        return documents.stream().mapToInt(DocIngestProgress::getChunksDone).sum();
    }

    public int getOverallPercent() {
        int total = getChunksTotal();
        if (total <= 0) {
            return getFilesTotal() == 0 ? 0 : (int) Math.round((getFilesDone() * 100.0) / getFilesTotal());
        }
        return (int) Math.round((getChunksDone() * 100.0) / total);
    }
}
