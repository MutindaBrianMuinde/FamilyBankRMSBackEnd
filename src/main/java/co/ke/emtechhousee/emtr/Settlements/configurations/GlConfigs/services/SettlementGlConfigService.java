package co.ke.emtechhousee.emtr.Settlements.configurations.GlConfigs.services;

import co.ke.emtechhousee.emtr.Settlements.configurations.GlConfigs.dto.SettlementGlConfigDTO;
import co.ke.emtechhousee.emtr.Settlements.configurations.GlConfigs.models.SettlementGlConfig.ApprovalStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;

public interface SettlementGlConfigService {

    SettlementGlConfigDTO createSettlementGlConfig(SettlementGlConfigDTO dto);

    SettlementGlConfigDTO updateSettlementGlConfig(Long id, SettlementGlConfigDTO dto);

    SettlementGlConfigDTO getById(Long id);

   Page<SettlementGlConfigDTO> getAllPaginated(Pageable pageable);

    Page<SettlementGlConfigDTO> getByApprovalStatus(ApprovalStatus status, Pageable pageable);

    Page<SettlementGlConfigDTO> search(String keyword, Pageable pageable);

    void delete(Long id);

    List<SettlementGlConfigDTO> getByStatus(Boolean status);

    SettlementGlConfigDTO approve(Long id);

    SettlementGlConfigDTO reject(Long id, String reason);
}