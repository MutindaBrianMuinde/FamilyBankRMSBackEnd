package co.ke.emtechhousee.emtr.Auditing.AuditTrail;

import org.springframework.data.domain.Page;
    import org.springframework.data.domain.Pageable;
    import org.springframework.data.jpa.repository.JpaRepository;
    import org.springframework.data.jpa.repository.Query;

    import java.util.Date;

    public interface AuditTrailRepo extends JpaRepository<AuditTrail, Long> {

        @Query("SELECT a FROM AuditTrail a WHERE DATE(a.timestamp) = :date order by a.timestamp desc")
        Page<AuditTrail> findByTimestampDate(Date date, Pageable pageable);
    }
