package co.ke.emtechhousee.emtr.Settlements.shared.repository;


import co.ke.emtechhousee.emtr.Settlements.shared.model.Settlements;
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

	@Query("""
        SELECT s FROM Settlements s
        WHERE s.moduleType.id  = :moduleTypeId
          AND s.session.id     = :sessionId
          AND s.settlementDate = :settlementDate
        ORDER BY s.id ASC
        """)
	Page<Settlements> findForReview(
			@Param("moduleTypeId")   Long moduleTypeId,
			@Param("sessionId")      Long sessionId,
			@Param("settlementDate") Date settlementDate,
			Pageable pageable
	);

	@Query("""
        SELECT s FROM Settlements s
        WHERE s.moduleType.id  = :moduleTypeId
          AND s.session.id     = :sessionId
          AND s.settlementDate = :settlementDate
        ORDER BY s.id ASC
        """)
	List<Settlements> findAllForSession(
			@Param("moduleTypeId")   Long moduleTypeId,
			@Param("sessionId")      Long sessionId,
			@Param("settlementDate") Date settlementDate
	);

	boolean existsByModuleType_IdAndSession_IdAndSettlementDate(Long moduleTypeId, Long sessionId, Date settlementDate);


	@Query("""
	    SELECT s FROM Settlements s
	    WHERE (:moduleTypeId IS NULL OR s.moduleType.id = :moduleTypeId)
	      AND (:sessionId IS NULL OR s.session.id = :sessionId)
	      AND (:settlementDate IS NULL OR DATE(s.settlementDate) = :settlementDate)
	      AND (
	            :search IS NULL OR
	            LOWER(s.referenceNumber) LIKE LOWER(CONCAT('%', :search, '%')) OR
	            LOWER(s.cardNumber) LIKE LOWER(CONCAT('%', :search, '%')) OR
	            LOWER(s.gl_account) LIKE LOWER(CONCAT('%', :search, '%')) OR
 	            LOWER(s.accountNumber) LIKE LOWER(CONCAT('%', :search, '%')) OR
	            LOWER(s.terminalNumber) LIKE LOWER(CONCAT('%', :search, '%')) OR
	            LOWER(s.transParticular) LIKE LOWER(CONCAT('%', :search, '%'))
	          )
	    ORDER BY s.id DESC
	""")
	Page<Settlements> searchSettlements(@Param("moduleTypeId") Long moduleTypeId, @Param("sessionId") Long sessionId, 
		@Param("settlementDate") Date settlementDate, @Param("search") String search, Pageable pageable);
                                
  
}