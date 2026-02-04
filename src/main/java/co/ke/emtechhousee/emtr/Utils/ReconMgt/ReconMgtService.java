package co.ke.emtechhousee.emtr.Utils.ReconMgt;

import co.ke.emtechhousee.emtr.Auditing.AuditTrail.AuditTrailProvider;
import co.ke.emtechhousee.emtr.ReconEngine.helperClasses.ReconHelperMethods;
import co.ke.emtechhousee.emtr.ReconEngine.helperClasses.ReconciliationResult;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.Utils.Analytics.DynamicAnalyticsRepository;
import co.ke.emtechhousee.emtr.Utils.Analytics.GeneralAnalytics;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.bind.annotation.RequestParam;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;

@Service
@Slf4j
@RequiredArgsConstructor
public class ReconMgtService {
    private final ReconMgtRepo reconMgtRepo;
    private final DynamicAnalyticsRepository dynamicAnalyticsRepository;
    private final AuditTrailProvider audit;
    private final ReconHelperMethods helperMethods;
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

    public ReconMgt findReconMgtByDateAndModuleType(Date date, ModuleType moduleType) {
       return reconMgtRepo.findByModuleTypeAndReconDate(moduleType,date).orElseThrow(()->new ResourceNotFoundException("Reconciliation for that date not found"));
    }
    public void saveReconMgtDetails(ModuleType moduleType, Date reconDate, Instant startTime, Instant endTime, ReconMgtStatus status) {
        ReconMgt reconMgt = reconMgtRepo.findByModuleTypeIdAndReconDate(moduleType.getId(), reconDate).orElse(new ReconMgt());

        long retryCount = reconMgt.getRetryCount() == null ? 0L : reconMgt.getRetryCount();

        if (reconMgt.getId() != null) {
            retryCount++;
        }
        GeneralAnalytics analytics = dynamicAnalyticsRepository.getAnalyticsByReconDateAndModuleTypeId(reconDate, moduleType.getId());

        reconMgt.setTotalRecords(analytics.getTotalRecords());
        reconMgt.setTotalMatches(analytics.getTotalMatches());
        reconMgt.setTotalNonMatched(analytics.getTotalNonMatched());
        reconMgt.setModuleType(moduleType);
        reconMgt.setReconDate(reconDate);
        reconMgt.setStartTime(startTime);
        reconMgt.setEndTime(endTime);
        reconMgt.setStatus(status);
        reconMgt.setRetryCount(retryCount);
        long processingTimeSeconds = Duration.between(startTime, endTime).getSeconds();
        reconMgt.setProcessingTimeSeconds(processingTimeSeconds);
        reconMgtRepo.save(reconMgt);
    }

    public ReconMgtRecords getAllReconMgtRecordsByModuleTypeId(@NonNull Long moduleTypeId) {
        AtomicReference<ReconMgtRecords> response = new AtomicReference<>();

        List<ReconMgtData> reconMgtDataRecords = new ArrayList<>();
        List<ReconMgt> reconMgts;
        reconMgts = reconMgtRepo.findAllByModuleTypeId(moduleTypeId);
        if (!reconMgts.isEmpty()) {
            reconMgts.forEach(reconMgt -> {
                ReconMgtData reconMgtData = ReconMgtData
                        .builder()
                        .initiatedBy(reconMgt.getInitiatedBy())
                        .reconDate(helperMethods.formatReconDate(reconMgt.getReconDate()))
                        .status(reconMgt.getStatus())
                        .moduleName(reconMgt.getModuleType().getModuleName())
                        .startTime(FORMATTER.format(reconMgt.getStartTime()))
                        .endTime(FORMATTER.format(reconMgt.getEndTime()))
                        .processingTimeSeconds(reconMgt.getProcessingTimeSeconds())
                        .totalRecords(reconMgt.getTotalRecords())
                        .manualMatched(reconMgt.getManualMatched())
                        .totalMatches(reconMgt.getTotalMatches())
                        .totalNonMatched(reconMgt.getTotalNonMatched())
                        .retryCount(reconMgt.getRetryCount())
                        .processType(reconMgt.getModuleType().getProcessType().toString())
                        .reconType(reconMgt.getModuleType().getReconType().toString())
                        .moduleTypeId(reconMgt.getModuleType().getId())
                        .build();
                reconMgtDataRecords.add(reconMgtData);
            });

            response.set(ReconMgtRecords.builder().message("Recon mgt records found").status(HttpStatus.OK.value()).data(reconMgtDataRecords).build());
        } else {
            log.info("Recon mgt records not found");

            response.set(ReconMgtRecords.builder().message("Recon mgt records not found").status(HttpStatus.NO_CONTENT.value()).build());
        }

        return response.get();
    }

    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault());



    public ResponseEntity<Map<String, Object>> fetchAllReconMgtRecords(Long moduleTypeId, @RequestParam int page, @RequestParam int size) {

        try {
            ReconMgtRecords fullResponse = getAllReconMgtRecordsByModuleTypeId(moduleTypeId);
            List<ReconMgtData> fullList = fullResponse.getData();

            if (fullList == null || fullList.isEmpty()) {
                return ResponseEntity.ok(Map.of(
                        "payload", Collections.emptyList(),
                        "currentPage", page,
                        "totalItems", 0,
                        "totalPages", 0
                ));
            }

            int start = page * size;
            int end = Math.min(start + size, fullList.size());

            if (start >= fullList.size()) {
                return ResponseEntity.ok(Map.of(
                        "payload", Collections.emptyList(),
                        "currentPage", page,
                        "totalItems", fullList.size(),
                        "totalPages", (int) Math.ceil((double) fullList.size() / size)
                ));
            }

            List<ReconMgtData> paginatedList = fullList.subList(start, end);

            Map<String, Object> responseMap = new HashMap<>();
            responseMap.put("payload", paginatedList);
            responseMap.put("currentPage", page);
            responseMap.put("totalItems", fullList.size());
            responseMap.put("totalPages", (int) Math.ceil((double) fullList.size() / size));

        // audit log

            return ResponseEntity.ok(responseMap);

        } catch (Exception e) {
            log.error("Error fetching recon management records: {}", e.getMessage());
            throw new RuntimeException("Error fetching recon management records.");
        }
    }
    public void deleteByModuleTypeId(@NonNull ModuleType moduleType,Date reconDate) {
        reconMgtRepo.deleteReconMgtByModuleType_IdAndReconDate(moduleType, reconDate);
    }
    public void deleteById(@NonNull Long id) {
        reconMgtRepo.deleteById(id);
    }

}
