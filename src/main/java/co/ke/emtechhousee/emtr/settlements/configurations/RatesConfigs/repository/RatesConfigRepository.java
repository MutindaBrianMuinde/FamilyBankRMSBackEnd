package co.ke.emtechhousee.emtr.settlements.configurations.RatesConfigs.repository;

import co.ke.emtechhousee.emtr.settlements.configurations.RatesConfigs.models.RatesConfig;
import co.ke.emtechhousee.emtr.settlements.configurations.RatesConfigs.models.RatesConfig.RateType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface RatesConfigRepository extends JpaRepository<RatesConfig, Long> {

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
}