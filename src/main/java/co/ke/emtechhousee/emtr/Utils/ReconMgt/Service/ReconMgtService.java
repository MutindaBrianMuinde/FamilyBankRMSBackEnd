package co.ke.emtechhousee.emtr.Utils.ReconMgt.Service;

import co.ke.emtechhousee.emtr.Auditing.AuditTrail.AuditTrailProvider;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventStatus;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventType;
import co.ke.emtechhousee.emtr.Auth.User.UserService;
import co.ke.emtechhousee.emtr.ReconEngine.helperClasses.ReconHelperMethods;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleSession;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleSessionRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.Utils.Analytics.DynamicAnalyticsRepository;
import co.ke.emtechhousee.emtr.Utils.Analytics.GeneralAnalyticsByGl;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.DTO.GLReconMgtData;
import co.ke.emtechhousee.emtr.Utils.Consants.SYSTEM_MODULES;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.DTO.ReconMgtData;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.DTO.ReconMgtRecords;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Enum.ReconMgtStatus;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Models.GLReconMgt;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Models.ReconMgt;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Repository.GlReconMgtRepo;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Repository.ReconMgtRepo;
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
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.stream.Collectors;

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
    private final GlReconMgtRepo glReconMgtRepo;
    private final ModuleSessionRepository moduleSessionRepository;
    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault());
    public ReconMgt findReconMgtByDateAndModuleType(Date date, ModuleType moduleType,ReconMgtStatus reconMgtStatus) {
       return reconMgtRepo.findByModuleTypeAndReconDateAndStatus(moduleType,date,reconMgtStatus).orElseThrow(()->new ResourceNotFoundException("Reconciliation for that date not found"));
    }

    @Transactional
    public void saveReconMgtDetails(ModuleType moduleType, List<GlMaintenance> validatedGls,
                                    Date reconDate, Instant startTime, Instant endTime, ModuleType.ProcessType processType,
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

        // update existing record if found, otherwise create new
        ReconMgt targetReconMgt;
        if (reconMgt != null) {
            targetReconMgt = reconMgt;
            targetReconMgt.setModuleType(moduleType);
            targetReconMgt.setReconDate(reconDate);
            targetReconMgt.setSession(session);
            targetReconMgt.setStatus(status);
            targetReconMgt.setProcessType(processType);
            targetReconMgt.setStartTime(startTime);
            targetReconMgt.setEndTime(endTime);
            targetReconMgt.setProcessingTimeSeconds(processingTimeSeconds);
            targetReconMgt.setInitiatedBy(initiatedBy);
            targetReconMgt.setRetryCount(retryCount);
            targetReconMgt.setGlCount((long) validatedGls.size());
        } else {
            targetReconMgt = ReconMgt.builder()
                    .moduleType(moduleType)
                    .reconDate(reconDate)
                    .session(session)
                    .status(status)
                    .processType(processType)
                    .startTime(startTime)
                    .endTime(endTime)
                    .processingTimeSeconds(processingTimeSeconds)
                    .initiatedBy(initiatedBy)
                    .retryCount(retryCount)
                    .glCount((long) validatedGls.size())
                    .build();
        }

        ReconMgt savedReconMgt = reconMgtRepo.save(targetReconMgt);

        List<GLReconMgt> glReconMgtList = new ArrayList<>(validatedGls.size());

        for (GlMaintenance glMaintenance : validatedGls) {
            GeneralAnalyticsByGl analytics = session != null
                    ? dynamicAnalyticsRepository.getAnalyticsByReconDateAndGlIdAndSession(
                    reconDate, glMaintenance.getId(), session.getId())
                    : dynamicAnalyticsRepository.getAnalyticsByReconDateAndGlId(
                    reconDate, glMaintenance.getId());

            glReconMgtList.add(
                    GLReconMgt.builder()
                            .glMaintenance(glMaintenance)
                            .totalRecords(analytics != null ? analytics.getTotalRecords() : 0L)
                            .totalMatches(analytics != null ? analytics.getTotalMatches() : 0L)
                            .totalNonMatched(analytics != null ? analytics.getTotalNonMatched() : 0L)
                            .reconMgt(savedReconMgt)
                            .build()
            );
        }

        if (reconMgt != null) {
            glReconMgtRepo.deleteByReconMgtId(savedReconMgt.getId());
        }

        glReconMgtRepo.saveAll(glReconMgtList);
    }


    public ReconMgtRecords getReconMgtRecordsPageable(Long moduleTypeId, Long sessionId, Date reconDate, int page, int size) {
        Pageable pageable = PageRequest.of(page, size, Sort.by("reconDate").descending());
        Page<ReconMgt> reconPage = reconMgtRepo.findByModuleTypeIdAndReconDateNullable(moduleTypeId, sessionId, reconDate, pageable);
        return buildReconMgtRecordsResponse(reconPage);
    }

    public ReconMgtRecords searchReconMgtRecordsPageable(String query, Long moduleTypeId, Long sessionId, Date reconDate, int page, int size) {
        Pageable pageable = PageRequest.of(page, size, Sort.by("reconDate").descending());
        Page<ReconMgt> reconPage = reconMgtRepo.searchByFilters(query, moduleTypeId, sessionId, reconDate, pageable);
        return buildReconMgtRecordsResponse(reconPage);
    }

    private ReconMgtRecords buildReconMgtRecordsResponse(Page<ReconMgt> reconPage) {
        Map<Long, List<GLReconMgtData>> glReconMgtMap = buildGlReconMgtMap(reconPage.getContent());

        List<ReconMgtData> reconMgtDataRecords = reconPage.getContent().stream().map(reconMgt ->
                ReconMgtData.builder()
                        .id(reconMgt.getId())
                        .initiatedBy(reconMgt.getInitiatedBy())
                        .reconDate(helperMethods.formatReconDate(reconMgt.getReconDate()))
                        .status(reconMgt.getStatus())
                        .moduleName(reconMgt.getModuleType().getModuleName())
                        .startTime(FORMATTER.format(reconMgt.getStartTime()))
                        .endTime(FORMATTER.format(reconMgt.getEndTime()))
                        .processingTimeSeconds(reconMgt.getProcessingTimeSeconds())
                        .retryCount(reconMgt.getRetryCount())
                        .glCount(reconMgt.getGlCount())
                        .processType(reconMgt.getModuleType().getProcessType().toString())
                        .reconType(reconMgt.getModuleType().getReconType().toString())
                        .moduleTypeId(reconMgt.getModuleType().getId())
                        .sessionName(reconMgt.getSession() != null ? reconMgt.getSession().getSessionName() : null)
                        .glReconMgts(glReconMgtMap.getOrDefault(reconMgt.getId(), Collections.emptyList()))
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

    private Map<Long, List<GLReconMgtData>> buildGlReconMgtMap(List<ReconMgt> reconMgts) {
        List<Long> reconMgtIds = reconMgts.stream()
                .map(ReconMgt::getId)
                .filter(Objects::nonNull)
                .toList();

        if (reconMgtIds.isEmpty()) {
            return Collections.emptyMap();
        }

        return glReconMgtRepo.findAllByReconMgtIdIn(reconMgtIds).stream()
                .map(this::toGlReconMgtData)
                .collect(Collectors.groupingBy(GLReconMgtData::getReconMgtId, LinkedHashMap::new, Collectors.toList()));
    }

    private GLReconMgtData toGlReconMgtData(GLReconMgt glReconMgt) {
        GlMaintenance glMaintenance = glReconMgt.getGlMaintenance();
        return GLReconMgtData.builder()
                .id(glReconMgt.getId())
                .reconMgtId(glReconMgt.getReconMgt() != null ? glReconMgt.getReconMgt().getId() : null)
                .glMaintenanceId(glMaintenance != null ? glMaintenance.getId() : null)
                .glName(glMaintenance != null ? glMaintenance.getGlName() : null)
                .glNumber(glMaintenance != null ? glMaintenance.getGlNumber() : null)
                .totalRecords(glReconMgt.getTotalRecords())
                .manualMatched(glReconMgt.getManualMatched())
                .totalMatches(glReconMgt.getTotalMatches())
                .totalNonMatched(glReconMgt.getTotalNonMatched())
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

    public ResponseEntity<Map<String, Object>> searchReconMgtRecords(
            @RequestParam(required = false) String query,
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
            ReconMgtRecords reconMgtRecords = searchReconMgtRecordsPageable(query, moduleTypeId, sessionId, reconDate, page, size);
            Map<String, Object> responseMap = new HashMap<>();
            responseMap.put("payload", reconMgtRecords.getData());
            responseMap.put("currentPage", reconMgtRecords.getCurrentPage());
            responseMap.put("totalItems", reconMgtRecords.getTotalItems());
            responseMap.put("totalPages", reconMgtRecords.getTotalPages());

            audit.log(SYSTEM_MODULES.RECON_MGT, AuditEventType.READ, AuditEventStatus.SUCCESS,
                    Map.of("Searching recon mgt records for Module", moduleName, "query", query == null ? "" : query),
                    "Initiated by: " + userService.getFullNameOrEmail());

            return ResponseEntity.ok(responseMap);

        } catch (Exception e) {
            log.error("Error searching recon management records: {}", e.getMessage());
            throw new RuntimeException("Error searching recon management records.", e);
        }
    }
public ReconMgt fetchLatestSuccessRmgtByModule(Long moduleTypeId, Long sessionId) {
   if (sessionId==null){
       return reconMgtRepo.findTopByModuleType_IdAndStatusOrderByReconDateDesc(
               moduleTypeId, ReconMgtStatus.COMPLETED).orElseThrow(() -> new ResourceNotFoundException("Unable to find latest success recon management record"));
   }else {
       return reconMgtRepo.findTopByModuleType_IdAndStatusOrderByReconDateDescSessionIdDesc(moduleTypeId, ReconMgtStatus.COMPLETED).orElseThrow(()->new ResourceNotFoundException("Unable to find latest success recon management record"));
   }
}
    public ReconMgt fetchSecondLatestSuccessRmgtByModule(Long moduleTypeId, Long sessionId) {

        List<ReconMgt> results;

        if (sessionId == null) {
            results = reconMgtRepo.findTop2ByModuleType_IdAndStatusOrderByReconDateDesc(
                    moduleTypeId,
                    ReconMgtStatus.COMPLETED);
        } else {
            results = reconMgtRepo.findTop2ByModuleType_IdAndStatusOrderByReconDateDescSessionIdDesc(
                    moduleTypeId,
                    ReconMgtStatus.COMPLETED);
        }
log.warn("the secon last record  is {}", results.stream().map(ReconMgt::getReconDate).collect(Collectors.toList()));
        if (results.size() < 2) {
//            throw new ResourceNotFoundException("Second latest successful recon management record not found");
            return results.get(0);
        }

        return results.get(1);
    }

    public ReconMgt fetcharliestSuccessRmgtByModule(Long moduleTypeId) {
        return reconMgtRepo.findTopByModuleType_IdAndStatusOrderByReconDateAsc(
                moduleTypeId, ReconMgtStatus.COMPLETED).orElseThrow(() -> new ResourceNotFoundException("Unable to find earliest success recon management record"));
    }
//    public ReconMgt fetcharliestSuccessRmgtByModuleAndSessionId(Long moduleTypeId) {
//        return reconMgtRepo.findTopByModuleType_IdAndStatusOrderByReconDateAsc(
//                moduleTypeId, ReconMgtStatus.COMPLETED).orElseThrow(() -> new ResourceNotFoundException("Unable to find earliest success recon management record"));
//    }

    public ResponseEntity<Map<String, Object>> fetchLatestSuccessfulReconDate(
            @NonNull Long moduleTypeId,
            Long sessionId
    ) {
        Optional<ReconMgt> latestRecon = sessionId != null
                ? reconMgtRepo.findTopByModuleType_IdAndStatusAndSession_IdOrderByReconDateDesc(
                        moduleTypeId, ReconMgtStatus.COMPLETED, sessionId)
                : reconMgtRepo.findTopByModuleType_IdAndStatusOrderByReconDateDesc(
                        moduleTypeId, ReconMgtStatus.COMPLETED);

        Map<String, Object> payload = new HashMap<>();
        payload.put(
                "reconDate",
                latestRecon
                        .map(ReconMgt::getReconDate)
                        .map(date -> new SimpleDateFormat("yyyy-MM-dd").format(date))
                        .orElse(null)
        );
        payload.put("moduleTypeId", moduleTypeId);
        payload.put("sessionId", sessionId);

        return ResponseEntity.ok(payload);
    }

    public void deleteByModuleTypeId(@NonNull ModuleType moduleType,Date reconDate,ReconMgtStatus reconMgtStatus) {
        reconMgtRepo.deleteReconMgtByModuleType_IdAndReconDateAndStatus(moduleType.getId(), reconDate,reconMgtStatus);
    }

    public void deleteByModuleTypeIdReconDateAndSessionId(@NonNull ModuleType moduleType,Date reconDate,Long sessionId) {
        reconMgtRepo.deleteReconMgtByModuleType_IdAndReconDateAndSession_Id(moduleType.getId(), reconDate,sessionId);
    }
    public void deleteById(@NonNull Long id) {
        reconMgtRepo.deleteById(id);
    }

    public ReconMgt findReconMgtByDateAndModuleTypeAndSessionId(Date reconDate, ModuleType moduleType, Long sessionId) {
       ModuleSession moduleSession= moduleSessionRepository.findById(sessionId).orElseThrow(() -> new ResourceNotFoundException("Unable to find session"));
       return reconMgtRepo.findByModuleTypeAndStatusAndReconDateAndSession(moduleType,ReconMgtStatus.COMPLETED,reconDate,moduleSession).orElseThrow(()->new ResourceNotFoundException("Unable to find recon management record"));
    }
}
