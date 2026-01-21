package co.ke.emtechhousee.emtr.Utils.ReconMgt;

import co.ke.emtechhousee.emtr.ReconEngine.helperClasses.ReconciliationResult;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.atomic.AtomicReference;

@Service
@Slf4j
@RequiredArgsConstructor
public class ReconMgtService {

    private final ReconMgtRepo reconMgtRepo;

    public void saveExecutionDetails(GlMaintenance gl, Date reconDate, long executionDuration, boolean isSuccess, String message) {
        ReconMgt existingRecon = reconMgtRepo.findByGlMaintenanceAndReconDate(gl, reconDate).orElse(null);

        if (existingRecon != null) {
            existingRecon.setRetryCount(existingRecon.getRetryCount() + 1);
            if (isSuccess) {
                existingRecon.setStatus(true);
                existingRecon.setSummaryMessage(null);
            } else {
                if (existingRecon.getStatus() == null || !existingRecon.getStatus()) {
                    existingRecon.setStatus(false);
                }
                existingRecon.setSummaryMessage(message);
            }
            reconMgtRepo.save(existingRecon);
        } else {
            ReconMgt reconMgt = new ReconMgt();
            reconMgt.setReconDate(reconDate);
            reconMgt.setStatus(isSuccess);
            reconMgt.setRetryCount(1L);
            reconMgtRepo.save(reconMgt);
        }
    }

    public void deleteReconMgmtByGlMaintanceId(GlMaintenance glMaintenance, Date reconDate) {
        reconMgtRepo.deleteByGlMaintenanceAndReconDate(glMaintenance, reconDate);
    }

}
