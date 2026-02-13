package co.ke.emtechhousee.emtr.Utils.ReconMgt;

import co.ke.emtechhousee.emtr.Auditing.AuditTrail.AuditTrailProvider;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventStatus;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventType;
import co.ke.emtechhousee.emtr.Auth.User.UserService;
import co.ke.emtechhousee.emtr.ReconEngine.helperClasses.ReconHelperMethods;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.Utils.Analytics.DynamicAnalyticsRepository;
import co.ke.emtechhousee.emtr.Utils.Analytics.GeneralAnalytics;
import co.ke.emtechhousee.emtr.Utils.Consants.SYSTEM_MODULES;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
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
    private final UserService userService;
    private final ModuleTypeRepo moduleTypeRepo;
    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault());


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
        log.info("Fetched {} recon management records for moduleTypeId {}", reconMgts.size(), moduleTypeId);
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


    public ReconMgtRecords getReconMgtRecordsPageable(Long moduleTypeId, int page, int size) {
        Pageable pageable = PageRequest.of(page, size, Sort.by("reconDate").descending());
        Page<ReconMgt> reconPage = reconMgtRepo.findByModuleTypeIdNullable(moduleTypeId, pageable);

        List<ReconMgtData> reconMgtDataRecords = reconPage.getContent().stream().map(reconMgt ->
                ReconMgtData.builder()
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
                        .build()
        ).toList();

        return ReconMgtRecords.builder()
                .message(reconMgtDataRecords.isEmpty() ? "Recon mgt records not found" : "Recon mgt records found")
                .status(reconMgtDataRecords.isEmpty() ? HttpStatus.NO_CONTENT.value() : HttpStatus.OK.value())
                .data(reconMgtDataRecords)
                .currentPage(reconPage.getNumber())
                .totalItems(reconPage.getTotalElements())
                .totalPages(reconPage.getTotalPages())
                .build();
    }





    public ResponseEntity<Map<String, Object>> fetchAllReconMgtRecords(
            @RequestParam(required = false) Long moduleTypeId,
            @RequestParam int page,
            @RequestParam int size) {

        String moduleName = "Unknown Module";
        if (moduleTypeId != null) {
            moduleName = moduleTypeRepo.findById(moduleTypeId)
                    .map(ModuleType::getModuleName)
                    .orElse("Unknown Module");
        }

        try {
            ReconMgtRecords reconMgtRecords = getReconMgtRecordsPageable(moduleTypeId, page, size);

            Map<String, Object> responseMap = new HashMap<>();
            responseMap.put("payload", reconMgtRecords.getData());
            responseMap.put("currentPage", reconMgtRecords.getCurrentPage());
            responseMap.put("totalItems", reconMgtRecords.getTotalItems());
            responseMap.put("totalPages", reconMgtRecords.getTotalPages());

            audit.log(SYSTEM_MODULES.RECON_MGT, AuditEventType.READ, AuditEventStatus.SUCCESS,
                    Map.of("Fetching recon mgt records for Module", moduleName),
                    "Initiated by: " + userService.getFullNameOrEmail());

            return ResponseEntity.ok(responseMap);

        } catch (Exception e) {
            log.error("Error fetching recon management records: {}", e.getMessage());
            throw new RuntimeException("Error fetching recon management records.", e);
        }
    }

    public void deleteByModuleTypeId(@NonNull ModuleType moduleType,Date reconDate) {
        reconMgtRepo.deleteReconMgtByModuleType_IdAndReconDate(moduleType.getId(), reconDate);
    }
    public void deleteById(@NonNull Long id) {
        reconMgtRepo.deleteById(id);
    }

}
