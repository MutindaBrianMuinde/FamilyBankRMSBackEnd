package co.ke.emtechhousee.emtr.Audit.repository;

import co.ke.emtechhousee.emtr.Audit.enums.AuditCategory;
import co.ke.emtechhousee.emtr.Audit.enums.AuditSeverity;
import co.ke.emtechhousee.emtr.Audit.enums.AuditStatus;
import co.ke.emtechhousee.emtr.Audit.model.AuditEvent;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.UUID;

public interface AuditEventRepository
        extends JpaRepository<AuditEvent, UUID>,
                JpaSpecificationExecutor<AuditEvent> {

    @Query("""
           SELECT e FROM AuditEvent e
           WHERE e.timestamp >= :start AND e.timestamp < :end
           ORDER BY e.timestamp DESC
           """)
    Page<AuditEvent> findByDate(
            @Param("start") Instant start,
            @Param("end")   Instant end,
            Pageable pageable
    );

    @Query("""
           SELECT e FROM AuditEvent e
           WHERE (:from IS NULL OR e.timestamp >= :from)
             AND (:to   IS NULL OR e.timestamp <= :to)
           """)
    Page<AuditEvent> findByRange(
            @Param("from") Instant from,
            @Param("to")   Instant to,
            Pageable pageable
    );

    @Query("""
           SELECT e FROM AuditEvent e
           WHERE e.category = :category
             AND (:from IS NULL OR e.timestamp >= :from)
             AND (:to   IS NULL OR e.timestamp <= :to)
           """)
    Page<AuditEvent> findByCategoryAndRange(
            @Param("category") AuditCategory category,
            @Param("from")     Instant from,
            @Param("to")       Instant to,
            Pageable pageable
    );
}
