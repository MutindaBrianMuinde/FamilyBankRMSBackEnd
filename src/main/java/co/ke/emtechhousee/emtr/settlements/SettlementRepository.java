package co.ke.emtechhousee.emtr.settlements;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface SettlementRepository extends JpaRepository<SettlementEntitity,Long> {

}
