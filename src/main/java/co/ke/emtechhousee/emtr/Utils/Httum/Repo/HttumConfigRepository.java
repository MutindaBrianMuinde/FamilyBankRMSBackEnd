package co.ke.emtechhousee.emtr.Utils.Httum.Repo;

import co.ke.emtechhousee.emtr.Utils.Httum.Model.HttumConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface HttumConfigRepository extends JpaRepository<HttumConfig, Long> {


    Optional<HttumConfig> findByModuleTypeAndApprovalStatusAndStatusTrue(
            ModuleType moduleType,
            HttumConfig.ApprovalStatus approvalStatus
    );

    boolean existsByModuleTypeAndApprovalStatusAndStatusTrue(
            ModuleType moduleType,
            HttumConfig.ApprovalStatus approvalStatus
    );


    @Query("SELECT h FROM HttumConfig h LEFT JOIN FETCH h.glEntryConfigs WHERE h.id = :id")
    Optional<HttumConfig> findByIdWithGlEntries(Long id);

    @Query("SELECT h FROM HttumConfig h LEFT JOIN FETCH h.glEntryConfigs g LEFT JOIN FETCH g.narrationConfig WHERE h.id = :id")
    Optional<HttumConfig> findByIdWithFullConfig(Long id);

    @Query("SELECT h FROM HttumConfig h LEFT JOIN FETCH h.glEntryConfigs WHERE h.moduleType.id = :moduleTypeId AND h.approvalStatus = :approvalStatus AND h.status = true")
    Optional<HttumConfig> findByModuleTypeIdWithGlEntries(Long moduleTypeId, HttumConfig.ApprovalStatus approvalStatus);

    List<HttumConfig> findByDeletedFalse();

    List<HttumConfig> findByApprovalStatusAndDeletedFalse(
            HttumConfig.ApprovalStatus status
    );
}