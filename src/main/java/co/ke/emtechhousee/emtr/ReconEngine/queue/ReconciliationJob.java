package co.ke.emtechhousee.emtr.ReconEngine.queue;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.List;

@Entity
@Table(name = "reconciliation_jobs")
@Getter
@Setter
public class ReconciliationJob {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    private Long moduleTypeId;
    private Long sessionId;
    private boolean proceedOnFileMiss;

    @ElementCollection
    @CollectionTable(name = "reconciliation_job_dates", joinColumns = @JoinColumn(name = "job_id"))
    @Column(name = "recon_date")
    private List<String> dates;

    private String requestedByUserId;

    @Enumerated(EnumType.STRING)
    private JobStatus status;
    private String resultMessage;
    private int lockRetryAttempts;
    private Instant requestedAt;
    private Instant completedAt;

}
