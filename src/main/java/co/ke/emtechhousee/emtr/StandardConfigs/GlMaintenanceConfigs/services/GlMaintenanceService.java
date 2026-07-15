package co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.services;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.dto.GlMaintenanceDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance.ApprovalStatus;
import java.util.List;

public interface GlMaintenanceService {
    GlMaintenanceDTO createGlMaintenance(GlMaintenanceDTO dto);
    GlMaintenanceDTO updateGlMaintenance(Long id, GlMaintenanceDTO dto);
    GlMaintenanceDTO getGlMaintenanceById(Long id);
    List<GlMaintenanceDTO> getGls();
    Page<GlMaintenanceDTO> getAllGlMaintenance(Pageable pageable); // Changed return type
    Page<GlMaintenanceDTO> getAllByApprovalStatus(ApprovalStatus approvalStatus, Pageable pageable);
    void deleteGlMaintenance(Long id);
    List<GlMaintenanceDTO> getGlMaintenanceByStatus(Boolean status);
    List<GlMaintenanceDTO> getActiveGlMaintenanceByModuleTypeId(Long moduleTypeId);
    boolean hasActiveGlWithFlagVarianceAsCharge(Long moduleTypeId);
    Page<GlMaintenanceDTO> search(String keyword, Boolean activeOnly, Pageable pageable);
    GlMaintenanceDTO approve(Long id);
    GlMaintenanceDTO reject(Long id, String reason);

}