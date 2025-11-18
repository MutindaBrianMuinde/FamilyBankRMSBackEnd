package co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.services;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.dto.GlMaintenanceDTO;
import java.util.List;

public interface GlMaintenanceService {
    GlMaintenanceDTO createGlMaintenance(GlMaintenanceDTO dto);
    GlMaintenanceDTO updateGlMaintenance(Long id, GlMaintenanceDTO dto);
    GlMaintenanceDTO getGlMaintenanceById(Long id);
    Page<GlMaintenanceDTO> getAllGlMaintenance(Pageable pageable); // Changed return type
    void deleteGlMaintenance(Long id);
    List<GlMaintenanceDTO> getGlMaintenanceByStatus(Boolean status);
    Page<GlMaintenanceDTO> search(String keyword, Pageable pageable);
}