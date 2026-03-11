package co.ke.emtechhousee.emtr.Utils.ReconMgt;

import co.ke.emtechhousee.emtr.Auditing.AuditTrail.AuditTrailProvider;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventStatus;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventType;
import co.ke.emtechhousee.emtr.Auth.User.UserService;
import co.ke.emtechhousee.emtr.ReconEngine.helperClasses.ReconHelperMethods;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleSession;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.Utils.Analytics.DynamicAnalyticsRepository;
import co.ke.emtechhousee.emtr.Utils.Analytics.GeneralAnalytics;
import co.ke.emtechhousee.emtr.Utils.Analytics.GeneralAnalyticsByGl;
import co.ke.emtechhousee.emtr.Utils.Consants.SYSTEM_MODULES;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import jakarta.transaction.Transactional;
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

    @Transactional
    public void saveReconMgtDetails(ModuleType moduleType, List<GlMaintenance> validatedGls,
                                    Date reconDate, Instant startTime, Instant endTime,
                                    ReconMgtStatus status, ModuleSession session) {

        ReconMgt reconMgt = session != null
                ? reconMgtRepo.findTopByModuleTypeIdAndReconDateAndSessionOrderByCreatedAtDesc(
                moduleType.getId(), reconDate, session)
                : reconMgtRepo.findTopByModuleTypeIdAndReconDateAndSessionIsNullOrderByCreatedAtDesc(
                moduleType.getId(), reconDate);

        long retryCount = 0L;
        if (reconMgt != null) {
            retryCount = reconMgt.getRetryCount() == null ? 1L : reconMgt.getRetryCount() + 1;
        }

        String initiatedBy = userService.getFullNameOrEmail();
        long processingTimeSeconds = Duration.between(startTime, endTime).getSeconds();

        List<ReconMgt> reconMgtList = new ArrayList<>(validatedGls.size());

        for (GlMaintenance glMaintenance : validatedGls) {
            GeneralAnalyticsByGl analytics = session != null
                    ? dynamicAnalyticsRepository.getAnalyticsByReconDateAndGlIdAndSession(
                    reconDate, glMaintenance.getId(), session.getId())
                    : dynamicAnalyticsRepository.getAnalyticsByReconDateAndGlId(
                    reconDate, glMaintenance.getId());

            reconMgtList.add(
                    ReconMgt.builder()
                            .initiatedBy(initiatedBy)
                            .glMaintenance(glMaintenance)
                            .totalRecords(analytics != null ? analytics.getTotalRecords() : 0L)
                            .totalMatches(analytics != null ? analytics.getTotalMatches() : 0L)
                            .totalNonMatched(analytics != null ? analytics.getTotalNonMatched() : 0L)
                            .moduleType(moduleType)
                            .reconDate(reconDate)
                            .startTime(startTime)
                            .endTime(endTime)
                            .status(status)
                            .retryCount(retryCount)
                            .processingTimeSeconds(processingTimeSeconds)
                            .session(session) // ← stamped here, null for non-session modules
                            .build()
            );
        }

        reconMgtRepo.saveAll(reconMgtList);
        log.info("Saved {} ReconMgt records for module={}, date={}, session={}",
                reconMgtList.size(), moduleType.getModuleName(), reconDate,
                session != null ? session.getSessionName() : "N/A");
    }

    public ReconMgtRecords getAllReconMgtRecordsByModuleTypeId(@NonNull Long moduleTypeId) {
        AtomicReference<ReconMgtRecords> response = new AtomicReference<>();

        List<ReconMgtData> reconMgtDataRecords = new ArrayList<>();
        List<ReconMgt> reconMgts;
        reconMgts = reconMgtRepo.findByModuleType_IdOrderByReconDateDesc(moduleTypeId);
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


    public ReconMgtRecords getReconMgtRecordsPageable(Long moduleTypeId, Long sessionId, Date reconDate, int page, int size) {
        Pageable pageable = PageRequest.of(page, size, Sort.by("reconDate").descending());
        Page<ReconMgt> reconPage = reconMgtRepo.findByModuleTypeIdAndReconDateNullable(moduleTypeId, sessionId, reconDate, pageable);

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
                        .sessionName(reconMgt.getSession() != null ? reconMgt.getSession().getSessionName() : null)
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
            @RequestParam(required = false) Long sessionId,
            @RequestParam(required = false) Date reconDate,
            @RequestParam int page,
            @RequestParam int size) {

        String moduleName = "Unknown Module";
        if (moduleTypeId != null) {
            moduleName = moduleTypeRepo.findById(moduleTypeId)
                    .map(ModuleType::getModuleName)
                    .orElse("Unknown Module");
        }

        try {
            ReconMgtRecords reconMgtRecords = getReconMgtRecordsPageable(moduleTypeId, sessionId, reconDate, page, size);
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
