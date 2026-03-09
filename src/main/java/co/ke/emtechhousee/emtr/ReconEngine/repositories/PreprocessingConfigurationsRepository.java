package co.ke.emtechhousee.emtr.ReconEngine.repositories;

import co.ke.emtechhousee.emtr.ReconEngine.models.PreprocessingConfigurations;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface PreprocessingConfigurationsRepository extends JpaRepository<PreprocessingConfigurations, Long> {

    List<PreprocessingConfigurations> findByModuleType_IdAndSourceTypeAndActiveTrue(
            Long moduleTypeId, SourceType sourceType);

    @Query("SELECT pc FROM PreprocessingConfigurations pc WHERE pc.moduleType.id = :moduleTypeId")
    Page<PreprocessingConfigurations> findByModuleType_Id(Long moduleTypeId, Pageable pageable);

    boolean existsByModuleType_IdAndSourceTypeAndColumnNameAndIdNot(
            Long moduleTypeId, SourceType sourceType, String columnName, Long id);

    boolean existsByModuleType_IdAndSourceTypeAndColumnName(
            Long moduleTypeId, SourceType sourceType, String columnName);

    boolean existsByModuleType_IdAndActiveTrueAndEngageValueStreamingTrue(Long moduleTypeId);


    Page<PreprocessingConfigurations> findAll(Pageable pageable);

    boolean existsByModuleType_IdAndActiveTrueAndEngageMultiPairerResolutionTrue(Long moduleType_id);
}