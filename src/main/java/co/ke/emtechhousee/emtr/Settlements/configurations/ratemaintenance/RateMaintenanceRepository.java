package co.ke.emtechhousee.emtr.Settlements.configurations.ratemaintenance;

import co.ke.emtechhousee.emtr.Settlements.configurations.ratemaintenance.enums.RangeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface RateMaintenanceRepository extends JpaRepository<RateMaintenance, Long> {

    boolean existsByRateCodeIgnoreCaseAndSubsidiary_IdAndModuleType_Id(String rateCode, Long subsidiaryId, Long moduleTypeId);

    boolean existsByRateCodeIgnoreCaseAndSubsidiary_IdAndModuleType_IdAndIdNot(String rateCode, Long subsidiaryId, Long moduleTypeId, Long id);

    @Query("""
            SELECT DISTINCT rm FROM RateMaintenance rm
            LEFT JOIN FETCH rm.rmRanges
            WHERE (:moduleTypeId IS NULL OR rm.moduleType.id = :moduleTypeId)
              AND (:subsidiaryId IS NULL OR rm.subsidiary.id = :subsidiaryId)
              AND (:status IS NULL OR rm.status = :status)
              AND (:rangeType IS NULL OR rm.rangeType = :rangeType)
              AND (
                :searchValue IS NULL OR :searchValue = '' OR
                LOWER(rm.rateCode) LIKE LOWER(CONCAT('%', :searchValue, '%'))
              )
            """)
    Page<RateMaintenance> fetchRateMaintenances(
            @Param("moduleTypeId") Long moduleTypeId,
            @Param("subsidiaryId") Long subsidiaryId,
            @Param("status") String status,
            @Param("rangeType") RangeType rangeType,
            @Param("searchValue") String searchValue,
            Pageable pageable
    );

    @Query("""
            SELECT rm FROM RateMaintenance rm
            LEFT JOIN FETCH rm.rmRanges
            WHERE rm.id = :id
            """)
    RateMaintenance findByIdWithRanges(@Param("id") Long id);


    @Query("""
    SELECT rm FROM RateMaintenance rm
    LEFT JOIN FETCH rm.rmRanges
    WHERE LOWER(rm.rateCode) = LOWER(:rateCode)
      AND rm.moduleType.id = :moduleTypeId
      AND rm.subsidiary.id = :subsidiaryId
      AND rm.status = 'VERIFIED'
""")
    Optional<RateMaintenance> findActiveRateByCodeAndModuleAndSubsidiary(
            @Param("rateCode") String rateCode,
            @Param("moduleTypeId") Long moduleTypeId,
            @Param("subsidiaryId") Long subsidiaryId
    );

    List<RateMaintenance> findAllActiveByModuleType_IdAndSubsidiary_Id(Long moduleTypeId, Long subsidiaryId);
}
