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


    public ReconMgt getAllReconciliationsByName(@NonNull String type) {
        AtomicReference<ReconMgt> response = new AtomicReference<>();

        List<ReconMgt> reconMgtDataRecords = new ArrayList<>();
        List<ReconMgt> reconMgts;
        reconMgts = reconMgtRepo.findAllByType(type);
        if (!reconMgts.isEmpty()) {
            reconMgts.forEach(reconMgt -> {
                ReconMgt reconMgtData = ReconMgt
                        .builder()
                        .id(reconMgt.getId())
                        .type(reconMgt.getType())
                        .status(reconMgt.getStatus())
                        .currency(reconMgt.getCurrency())
                        .subsidiary(reconMgt.getSubsidiary())
                        .initiatedBy(reconMgt.getInitiatedBy())
                        .loadingDate(reconMgt.getLoadingDate())
                        .reconDate(reconMgt.getReconDate())
                        .matches(Objects.requireNonNullElse(reconMgt.getMatches(), 0))
                        .spillOvers(Objects.requireNonNullElse(reconMgt.getSpillOvers(), 0))
                        .autoReversals(Objects.requireNonNullElse(reconMgt.getAutoReversals(), 0))
                        .manualRecords(Objects.requireNonNullElse(reconMgt.getManualRecords(), 0))
                        .exceptions(Objects.requireNonNullElse(reconMgt.getExceptions(), 0))
                        .manualCompletions(Objects.requireNonNullElse(reconMgt.getManualCompletions(), 0))
                        .allRecords(Objects.requireNonNullElse(reconMgt.getAllRecords(), 0))
                        .manualVerifications(Objects.requireNonNullElse(reconMgt.getManualVerifications(), 0))
                        .build();
                reconMgtDataRecords.add(reconMgtData);
            });

//            response.set(ReconMgt.builder().message(type + " reconciliations records found").status(HttpStatus.OK.value()).data(reconMgtDataRecords).build());
        } else {
//            response.set(ReconMgt.builder().message("\"Airtime reconciliation records not found").status(HttpStatus.NO_CONTENT.value()).build());
        }

        return response.get();
    }

    public ReconMgt getAllRecords() {
        AtomicReference<ReconMgt> response = new AtomicReference<>();

        List<ReconMgt> reconMgtDataRecords = new ArrayList<>();
        List<ReconMgt> reconMgts = new ArrayList<>();
        reconMgts = reconMgtRepo.findAll();

        if (!reconMgts.isEmpty()) {
            reconMgts.forEach(reconMgt -> {
                ReconMgt reconMgtData = ReconMgt
                        .builder()
                        .id(reconMgt.getId())
                        .type(reconMgt.getType())
                        .status(reconMgt.getStatus())
                        .reconDate(reconMgt.getReconDate())
                        .spillOvers(reconMgt.getSpillOvers())
                        .matches(reconMgt.getMatches())
                        .exceptions(reconMgt.getExceptions())
                        .build();

                reconMgtDataRecords.add(reconMgtData);
            });

            //response.set(ReconMgt.builder().message("Airtime reconciliations records found").status(HttpStatus.OK.value()).data(reconMgtDataRecords).build());
        } else {
            //response.set(ReconMgtRecords.builder().message("\"Airtime reconciliation records not found").status(HttpStatus.NO_CONTENT.value()).build());
        }

        return response.get();
    }

    public void saveExecutionDetails(GlMaintenance gl, Date reconDate, long executionDuration, boolean isSuccess, String message) {
        ReconMgt existingRecon = reconMgtRepo.findByGlMaintenanceAndReconDate(gl, reconDate).orElse(null);

        if (existingRecon != null) {
            existingRecon.setRetryCount(existingRecon.getRetryCount() + 1);
            existingRecon.setTimeTaken(executionDuration / 1000);
            if (isSuccess) {
                existingRecon.setStatus(true);
                existingRecon.setSummaryMessage(null); // Clear error on success
            } else {
                if (existingRecon.getStatus() == null || !existingRecon.getStatus()) {
                    existingRecon.setStatus(false);
                }
                existingRecon.setSummaryMessage(message);
            }
            existingRecon.setUpdatedOn(new Date());
            reconMgtRepo.save(existingRecon);
        } else {
            ReconMgt reconMgt = new ReconMgt();
            reconMgt.setReconDate(reconDate);
            reconMgt.setGlMaintenance(gl);
            reconMgt.setStatus(isSuccess);
            reconMgt.setTimeTaken(executionDuration / 1000);
            reconMgt.setLoadingDate(new Date());
            reconMgt.setUpdatedOn(new Date());
            reconMgt.setRetryCount(1L);
            reconMgtRepo.save(reconMgt);
        }
    }

    public void deleteReconMgmtByGlMaintanceId(GlMaintenance glMaintenance, Date reconDate) {
        reconMgtRepo.deleteByGlMaintenanceAndReconDate(glMaintenance, reconDate);
    }

}
