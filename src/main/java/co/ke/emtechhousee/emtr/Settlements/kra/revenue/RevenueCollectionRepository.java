package co.ke.emtechhousee.emtr.Settlements.kra.revenue;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface RevenueCollectionRepository extends JpaRepository<RevenueCollection, Long> {

}
