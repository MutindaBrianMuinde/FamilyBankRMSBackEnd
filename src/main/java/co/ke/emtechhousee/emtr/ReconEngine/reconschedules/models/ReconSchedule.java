package co.ke.emtechhousee.emtr.ReconEngine.reconschedules.models;

import co.ke.emtechhousee.emtr.ReconEngine.reconschedules.enums.*;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleSession;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.HashSet;
import java.util.Set;

@Entity
@Table(name = "recon_schedule", indexes = {
        @Index(name = "idx_recon_schedule_due", columnList = "status, next_run_at"),
        @Index(name = "idx_recon_schedule_module", columnList = "module_type_id")
})
@Getter
@Setter
@NoArgsConstructor
public class ReconSchedule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Version
    private Long version;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "module_type_id", nullable = false)
    private ModuleType moduleType;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "session_id")          // null for modules without sessions
    private ModuleSession session;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ScheduleFrequency frequency;

    @Enumerated(EnumType.STRING)
    @Column(name = "on_file_miss", nullable = false, length = 40)
    private ProceedPolicy onFileMiss = ProceedPolicy.FAIL;

    @Enumerated(EnumType.STRING)
    @Column(name = "on_date_mismatch", nullable = false, length = 40)
    private ProceedPolicy onDateMismatch = ProceedPolicy.FAIL;

    @Column(name = "time_of_day", nullable = false)      // HH:mm
    private LocalTime timeOfDay;

    @Column(name = "days_of_week", length = 40)          // WEEKLY, e.g. "MONDAY,THURSDAY"
    private String daysOfWeek;

    @Column(name = "day_of_month")                       // MONTHLY, 1-31
    private Integer dayOfMonth;

    @Column(name = "last_day_of_month", nullable = false)
    private boolean lastDayOfMonth = false;              // MONTHLY alternative to dayOfMonth

    @Column(name = "active_from")
    private LocalDate activeFrom;

    @Column(name = "active_until")
    private LocalDate activeUntil;

    @Column(name = "skip_weekends", nullable = false)
    private boolean skipWeekends = false;

    @ElementCollection
    @CollectionTable(name = "recon_schedule_skip_date",
            joinColumns = @JoinColumn(name = "schedule_id"))
    @Column(name = "skip_date")
    private Set<LocalDate> skipDates = new HashSet<>();

    @Enumerated(EnumType.STRING)
    @Column(name = "recon_date_mode", nullable = false, length = 30)
    private ReconDateMode reconDateMode = ReconDateMode.PREVIOUS_DAY;

    @Column(name = "range_days")                         // only for LAST_N_DAYS_RANGE
    private Integer rangeDays;


    @ElementCollection
    @CollectionTable(name = "recon_schedule_recipient",
            joinColumns = @JoinColumn(name = "schedule_id"))
    @Column(name = "email", nullable = false, length = 150)
    private Set<String> recipientEmails = new HashSet<>();

    @Enumerated(EnumType.STRING)
    @Column(name = "misfire_policy", nullable = false, length = 20)
    private MisfirePolicy misfirePolicy = MisfirePolicy.RUN_ONCE;

    @Column(name = "misfire_grace_minutes", nullable = false)
    private int misfireGraceMinutes = 60;

    @Column(name = "max_retries", nullable = false)
    private int maxRetries = 2;

    @Column(name = "retry_delay_minutes", nullable = false)
    private int retryDelayMinutes = 15;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ScheduleStatus status = ScheduleStatus.ACTIVE;

    @Column(name = "next_run_at")                        // wall-clock time in scheduler.timezone
    private LocalDateTime nextRunAt;

    @Column(name = "last_run_at")
    private LocalDateTime lastRunAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "last_run_outcome", length = 30)
    private RunOutcome lastRunOutcome;

    @Column(name = "created_by", length = 150)
    private String createdBy;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_by", length = 150)
    private String updatedBy;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}