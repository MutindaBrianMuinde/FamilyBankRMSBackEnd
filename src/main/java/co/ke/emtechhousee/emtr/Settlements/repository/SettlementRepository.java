package co.ke.emtechhousee.emtr.Settlements.repository;


import co.ke.emtechhousee.emtr.Settlements.model.Settlements;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;
import org.springframework.data.repository.query.Param;
import java.util.*;


@Repository
public interface SettlementRepository extends JpaRepository<Settlements, Long> {

	@Query("SELECT s FROM Settlements s WHERE s.moduleType.id = :moduleTypeId AND DATE(s.settlementDate) = :settlementDate")
	List<Settlements> findByModuleAndDate(@Param("moduleTypeId") Long moduleTypeId, @Param("settlementDate") Date settlementDate);

	@Query("SELECT s FROM Settlements s WHERE s.moduleType.id = :moduleTypeId AND DATE(s.settlementDate) = :date")
    Page<Settlements> findByModuleAndDate(@Param("moduleTypeId") Long moduleTypeId,  @Param("date") Date date,Pageable pageable);
                                
  
}