package co.ke.emtechhousee.emtr.Settlements.shared.repository;


import co.ke.emtechhousee.emtr.Settlements.shared.model.Settlements;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;


@Repository
public interface SettlementRepository extends JpaRepository<Settlements, Long> {

}