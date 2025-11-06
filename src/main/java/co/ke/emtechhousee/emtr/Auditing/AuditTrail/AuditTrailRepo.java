package co.ke.emtechhousee.emtr.Auditing.AuditTrail;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Date;
import java.util.List;

public interface AuditTrailRepo extends JpaRepository<AuditTrail, Long> {

    @Query(nativeQuery = true, value = "select * from audit_trail where date(timestamp) =:date order by timestamp")
    List<AuditTrail> findByTimestampDate(Date date, Pageable pageable);
}
