package co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.services;


import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.dto.GlMaintenanceDTO;
import java.util.List;

public interface GlMaintenanceService {
    GlMaintenanceDTO createGlMaintenance(GlMaintenanceDTO dto);
    GlMaintenanceDTO updateGlMaintenance(Long id, GlMaintenanceDTO dto);
    GlMaintenanceDTO getGlMaintenanceById(Long id);
    List<GlMaintenanceDTO> getAllGlMaintenance();
    void deleteGlMaintenance(Long id);
    List<GlMaintenanceDTO> getGlMaintenanceByStatus(Boolean status);
}