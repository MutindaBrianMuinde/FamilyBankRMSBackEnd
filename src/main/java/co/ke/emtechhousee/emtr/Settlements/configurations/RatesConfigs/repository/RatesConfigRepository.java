package co.ke.emtechhousee.emtr.Settlements.configurations.RatesConfigs.repository;

import co.ke.emtechhousee.emtr.Settlements.configurations.RatesConfigs.enums.RateType;
import co.ke.emtechhousee.emtr.Settlements.configurations.RatesConfigs.models.RatesConfig;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface RatesConfigRepository extends JpaRepository<RatesConfig, Long> {

    Optional<RatesConfig> findFirstByModuleType_IdAndRateType(Long moduleTypeId, RateType rateType);

    List<RatesConfig> findByStatus(Boolean status);

    Page<RatesConfig> findByRateType(RateType rateType, Pageable pageable);

    boolean existsByRateTypeAndModuleType_IdAndSubsidiary_Id(
            RateType rateType,
            Long moduleTypeId,
            Long subsidiaryId
    );

    @Query("""
        SELECT r FROM RatesConfig r
        WHERE CAST(r.percentage AS string) LIKE %:keyword%
           OR LOWER(r.rateType) LIKE LOWER(CONCAT('%', :keyword, '%'))
           OR LOWER(r.moduleType.moduleName) LIKE LOWER(CONCAT('%', :keyword, '%'))
           OR LOWER(r.subsidiary.subsidiaryName) LIKE LOWER(CONCAT('%', :keyword, '%'))
    """)
    Page<RatesConfig> search(@Param("keyword") String keyword, Pageable pageable);

    @Query("""
            SELECT rc FROM RatesConfig rc
            WHERE rc.moduleType.id = :moduleTypeId
              AND rc.rateType      = :rateType
              AND rc.status        = true
            """)
    Optional<RatesConfig> findActiveByModuleTypeAndRateType(@Param("moduleTypeId") Long     moduleTypeId, @Param("rateType")     RateType rateType);
}