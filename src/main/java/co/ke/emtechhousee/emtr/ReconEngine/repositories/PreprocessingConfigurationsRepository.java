package co.ke.emtechhousee.emtr.ReconEngine.repositories;

import co.ke.emtechhousee.emtr.ReconEngine.models.PreprocessingConfigurations;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface PreprocessingConfigurationsRepository extends JpaRepository<PreprocessingConfigurations, Long> {

    List<PreprocessingConfigurations> findByModuleType_IdAndSourceTypeAndActiveTrue(
            Long moduleTypeId, SourceType sourceType);

    @Query("SELECT pc FROM PreprocessingConfigurations pc WHERE pc.moduleType.id = :moduleTypeId")
    Page<PreprocessingConfigurations> findByModuleType_Id(Long moduleTypeId, Pageable pageable);

    @Query("""
       SELECT CASE WHEN COUNT(e) > 0 THEN true ELSE false END
       FROM PreprocessingConfigurations e
       WHERE e.moduleType.id = :moduleTypeId
       AND (:sourceType IS NULL OR e.sourceType = :sourceType)
       AND (:columnName IS NULL OR LOWER(TRIM(e.columnName)) = :columnName)
       AND (:id IS NULL OR e.id <> :id)
       """)
    boolean existsDuplicate(
            @Param("moduleTypeId") Long moduleTypeId,
            @Param("sourceType") SourceType sourceType,
            @Param("columnName") String columnName,
            @Param("id") Long id
    );

    boolean existsByModuleType_IdAndActiveTrueAndEngageValueStreamingTrue(Long moduleTypeId);

    Page<PreprocessingConfigurations> findAll(Pageable pageable);

    boolean existsByModuleType_IdAndActiveTrueAndEngageMultiPairerResolutionTrue(Long moduleType_id);

    boolean existsByModuleType_IdAndActiveTrueAndIsControlledGlTrue(Long moduleTypeId);

    boolean existsByModuleType_IdAndActiveTrueAndEngagePredictiveMatchingTrue(Long moduleTypeId);
}

