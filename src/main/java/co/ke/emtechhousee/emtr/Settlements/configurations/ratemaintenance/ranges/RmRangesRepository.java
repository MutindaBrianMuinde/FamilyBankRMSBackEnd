package co.ke.emtechhousee.emtr.Settlements.configurations.ratemaintenance.ranges;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface RmRangesRepository extends JpaRepository<RmRanges, Long> {
}
