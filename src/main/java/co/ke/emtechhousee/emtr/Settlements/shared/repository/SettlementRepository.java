package co.ke.emtechhousee.emtr.Settlements.shared.repository;


import co.ke.emtechhousee.emtr.Settlements.shared.model.Settlements;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;
import org.springframework.data.repository.query.Param;
import java.util.*;



@Repository
public interface SettlementRepository extends JpaRepository<Settlements, Long> {

	@Query("SELECT s FROM Settlements s WHERE s.moduleType.id = :moduleTypeId AND DATE(s.settlementDate) = :settlementDate order by s.partTranType asc")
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

	@Query("SELECT s FROM Settlements s WHERE s.glMaintenance.id = :glId AND FUNCTION('DATE', s.settlementDate) BETWEEN :from AND :to ORDER BY s.settlementDate ASC, s.id ASC")
	List<Settlements> findByGlIdAndDateRange(@Param("glId") Long glId, @Param("from") Date from, @Param("to") Date to);

   @Query(value = """
    SELECT * FROM settlements s
    WHERE (:moduleTypeId IS NULL OR s.module_type_id = :moduleTypeId)
      AND (:sessionId IS NULL OR s.module_session_id = :sessionId)
      AND (CAST(:settlementDate AS DATE) IS NULL OR DATE(s.settlement_date) = CAST(:settlementDate AS DATE))
      AND (
            CAST(:search AS TEXT) IS NULL OR
            LOWER(s.reference_number) LIKE LOWER(CONCAT('%', :search, '%')) OR
            LOWER(s.card_number) LIKE LOWER(CONCAT('%', :search, '%')) OR
            LOWER(s.gl_account) LIKE LOWER(CONCAT('%', :search, '%')) OR
            LOWER(s.account_number) LIKE LOWER(CONCAT('%', :search, '%')) OR
            LOWER(s.terminal_number) LIKE LOWER(CONCAT('%', :search, '%')) OR
            LOWER(s.trans_particular) LIKE LOWER(CONCAT('%', :search, '%'))
          )
      ORDER BY s.id DESC
    """, nativeQuery = true)
		Page<Settlements> searchSettlements(
		        @Param("moduleTypeId") Long moduleTypeId,
		        @Param("sessionId") Long sessionId,
		        @Param("settlementDate") Date settlementDate,
		        @Param("search") String search,
		        Pageable pageable
		);


		void deleteByModuleTypeAndSettlementDate(ModuleType moduleType, Date settlementDate);

		void deleteByModuleTypeAndSettlementDateAndSession_Id(ModuleType moduleType, Date settlementDate, Long session);

		@Query("SELECT s FROM Settlements s WHERE s.moduleType.id = :moduleTypeId " +
	       "AND s.settlementDate = :date AND s.transactionType = :transactionType")
		List<Settlements> findByModuleAndDateAndTransactionType(@Param("moduleTypeId") Long moduleTypeId, @Param("date") Date date, @Param("transactionType") String transactionType);


		@Query("""
    SELECT s FROM Settlements s
    WHERE s.moduleType.id = :moduleTypeId
      AND s.settlementDate = :date
      AND s.transactionType = :transactionType
      AND (
         UPPER(s.referenceNumber) LIKE '%REVERSAL%'
         OR UPPER(s.referenceNumber) LIKE '%RVSL%'
         OR UPPER(s.referenceNumber) LIKE '%REVERSED%'
         OR UPPER(s.referenceNumber) LIKE '%REV%'
      )
    """)
		List<Settlements> findPaymentDebitReversals(@Param("moduleTypeId") Long moduleTypeId,  @Param("date") Date date, @Param("transactionType") String transactionType);

		@Query("""
	    SELECT s FROM Settlements s
	    WHERE s.moduleType.id = :moduleTypeId
	      AND s.settlementDate = :date
	      AND s.transactionType = :transactionType
	      AND LOWER(s.referenceNumber) LIKE LOWER(CONCAT('%', :referenceNumber, '%'))
	      AND s.partTranType = :partTranType
		""")
		List<Settlements> findByModuleAndDateAndTransactionTypeAndReferenceNumberLikeAndPartTranType(@Param("moduleTypeId") Long moduleTypeId, @Param("date") Date date, @Param("transactionType") String transactionType, @Param("referenceNumber") String referenceNumber, @Param("partTranType") String partTranType);
   

    @Query("""
    SELECT s FROM Settlements s
    WHERE s.moduleType.id = :moduleTypeId
      AND s.settlementDate = :date
      AND s.transactionType = :transactionType
      AND LOWER(s.referenceNumber) LIKE '%replac%'
      AND LOWER(s.referenceNumber) NOT LIKE '%ex%'
      AND s.partTranType = :partTranType
    """)
		List<Settlements> findCardReplacementFees(@Param("moduleTypeId") Long moduleTypeId, @Param("date") Date date, @Param("transactionType") String transactionType, @Param("referenceNumber") String referenceNumber, @Param("partTranType") String partTranType);
    

    @Query("""
		    SELECT s FROM Settlements s
		    WHERE s.moduleType.id = :moduleTypeId
		      AND s.settlementDate = :date
		      AND s.transactionType = :transactionType
		      AND LOWER(s.referenceNumber) LIKE '%ex%'
		      AND s.partTranType = :partTranType
		    """)
		List<Settlements> findExciseCardReplacementFees(@Param("moduleTypeId") Long moduleTypeId, @Param("date") Date date, @Param("transactionType") String transactionType, @Param("referenceNumber") String referenceNumber, @Param("partTranType") String partTranType);

		@Query("SELECT s FROM Settlements s WHERE s.moduleType.id = :moduleTypeId " +
       "AND s.settlementDate = :date " +
       "AND s.transactionType = :transactionType " +
       "AND s.performance = :performance AND s.partTranType = :partTranType")
		List<Settlements> findByModuleAndDateAndTransactionTypeAndPerformanceAndPartTranType(@Param("moduleTypeId") Long moduleTypeId, @Param("date") Date date, @Param("transactionType") String transactionType, @Param("performance") String performance, @Param("partTranType") String partTranType);


		@Query("SELECT s FROM Settlements s WHERE s.moduleType.id = :moduleTypeId " +
       "AND s.settlementDate = :date " +
       "AND s.performance = :performance")
		List<Settlements> findByModuleAndDateAndPerformance(@Param("moduleTypeId") Long moduleTypeId, @Param("date") Date date, @Param("performance") String performance);

		List<Settlements> findAllByModuleTypeIdAndSettlementDate(Long moduleTypeId, Date settlementDate);
}
