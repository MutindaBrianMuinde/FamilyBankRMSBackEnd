package co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.services;

import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.dto.*;
import org.springframework.core.io.Resource;
import org.springframework.web.multipart.MultipartFile;

public interface ExcelService {
    Resource downloadTemplate();
    ExcelImportResponse importGlMaintenance(MultipartFile file);
}