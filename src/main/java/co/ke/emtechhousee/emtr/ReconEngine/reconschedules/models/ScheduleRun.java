package co.ke.emtechhousee.emtr.ReconEngine.reconschedules.models;

import co.ke.emtechhousee.emtr.ReconEngine.reconschedules.enums.RunOutcome;
import co.ke.emtechhousee.emtr.ReconEngine.reconschedules.enums.RunTrigger;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "schedule_run",
        uniqueConstraints = @UniqueConstraint(name = "uk_schedule_run_slot",
                columnNames = {"schedule_id", "scheduled_for", "attempt"}),
        indexes = {
                @Index(name = "idx_schedule_run_schedule", columnList = "schedule_id, scheduled_for"),
                @Index(name = "idx_schedule_run_retry", columnList = "next_retry_at"),
                @Index(name = "idx_schedule_run_node", columnList = "node_id, outcome")
        })
@Getter
@Setter
@NoArgsConstructor
public class ScheduleRun {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "schedule_id", nullable = false)
    private ReconSchedule schedule;

    @Enumerated(EnumType.STRING)
    @Column(name = "trigger_type", nullable = false, length = 20)
    private RunTrigger triggerType;

    @Column(name = "scheduled_for", nullable = false)
    private LocalDateTime scheduledFor;

    @Column(nullable = false)
    private int attempt = 1;

    @Column(name = "recon_date")
    private LocalDate reconDate;

    @Column(name = "range_start")
    private LocalDate rangeStart;

    @Column(name = "range_end")
    private LocalDate rangeEnd;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private RunOutcome outcome = RunOutcome.RUNNING;

    @Column(name = "started_at")
    private LocalDateTime startedAt;

    @Column(name = "finished_at")
    private LocalDateTime finishedAt;

    @Column(name = "node_id", length = 100)
    private String nodeId;

    @Column(name = "triggered_by", length = 150)
    private String triggeredBy;

    @Column(length = 2000)
    private String message;

    @Column(name = "next_retry_at")
    private LocalDateTime nextRetryAt;

    @Column(name = "notified_at")
    private LocalDateTime notifiedAt;
}