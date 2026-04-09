package co.ke.emtechhousee.emtr.Settlements.configurations.GlConfigs.repository;

import co.ke.emtechhousee.emtr.Settlements.configurations.GlConfigs.enums.ApprovalStatus;
import co.ke.emtechhousee.emtr.Settlements.configurations.GlConfigs.enums.ConfigType;
import co.ke.emtechhousee.emtr.Settlements.configurations.GlConfigs.models.SettlementGlConfig;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface SettlementGlConfigRepository extends JpaRepository<SettlementGlConfig, Long> {

    List<SettlementGlConfig> findByModuleType_Id(Long moduleTypeId);

    List<SettlementGlConfig> findByStatus(Boolean status);

    Page<SettlementGlConfig> findByApprovalStatus(ApprovalStatus approvalStatus, Pageable pageable);

    boolean existsByConfigTypeAndModuleType_IdAndCurrency_IdAndSubsidiary_Id(
           ConfigType configType,
            Long moduleTypeId,
            Long currencyId,
            Long subsidiaryId
    );

    @Query("""
            SELECT gl FROM SettlementGlConfig gl
            WHERE LOWER(gl.glAccount) LIKE LOWER(CONCAT('%', :keyword, '%'))
               OR LOWER(gl.configType) LIKE LOWER(CONCAT('%', :keyword, '%'))
            """)
    Page<SettlementGlConfig> search(String keyword, Pageable pageable);
}