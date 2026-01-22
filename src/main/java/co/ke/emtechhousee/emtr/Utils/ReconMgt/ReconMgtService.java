package co.ke.emtechhousee.emtr.Utils.ReconMgt;

import co.ke.emtechhousee.emtr.ReconEngine.helperClasses.ReconciliationResult;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.Utils.Analytics.DynamicAnalyticsRepository;
import co.ke.emtechhousee.emtr.Utils.Analytics.GeneralAnalytics;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;

@Service
@Slf4j
@RequiredArgsConstructor
public class ReconMgtService {

    private final ReconMgtRepo reconMgtRepo;
    private final DynamicAnalyticsRepository dynamicAnalyticsRepository;
//
//    public void saveExecutionDetails(ModuleType moduleType, Date reconDate, long executionDuration, boolean isSuccess, String message) {
//        ReconMgt existingRecon = reconMgtRepo.findByModuleTypeIdAndReconDate(moduleType.getId(), reconDate).orElse(null);
//
//        if (existingRecon != null) {
//            existingRecon.setRetryCount(existingRecon.getRetryCount() + 1);
//            if (isSuccess) {
//                existingRecon.setStatus(ReconMgtStatus.COMPLETED);
//                existingRecon.setSummaryMessage(null);
//            } else {
//                if (existingRecon.getStatus() == null || !existingRecon.getStatus()) {
//                    existingRecon.setStatus(ReconMgtStatus.FAILED);
//                }
//                existingRecon.setSummaryMessage(message);
//            }
//            reconMgtRepo.save(existingRecon);
//        } else {
//            ReconMgt reconMgt = new ReconMgt();
//            reconMgt.setReconDate(reconDate);
//            reconMgt.setStatus(isSuccess);
//            reconMgt.setRetryCount(1L);
//            reconMgtRepo.save(reconMgt);
//        }
//    }

    public void saveReconMgtDetails(ModuleType moduleType, Date reconDate, Instant startTime, Instant endTime, ReconMgtStatus status) {
        GeneralAnalytics analytics = dynamicAnalyticsRepository.getAnalyticsByReconDateAndModuleTypeId(reconDate, moduleType.getId());
        ReconMgt reconMgt = new ReconMgt();
        reconMgt.setTotalRecords(analytics.getTotalRecords());
        reconMgt.setTotalMatches(analytics.getTotalMatches());
        reconMgt.setTotalNonMatched(analytics.getTotalNonMatched());
        reconMgt.setModuleType(moduleType);
        reconMgt.setReconDate(reconDate);
        reconMgt.setStartTime(startTime);
        reconMgt.setEndTime(endTime);
        reconMgt.setStatus(status);
        long processingTimeSeconds = Duration.between(startTime, endTime).getSeconds();
        reconMgt.setProcessingTimeSeconds(processingTimeSeconds);
        reconMgtRepo.save(reconMgt);
    }


}
