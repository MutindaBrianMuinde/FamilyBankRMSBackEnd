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
import co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.Repository.ReconStatusRepo;
import co.ke.emtechhousee.emtr.Utils.Analytics.DynamicAnalyticsRepository;
import co.ke.emtechhousee.emtr.Utils.Analytics.GeneralAnalyticsByGl;
import co.ke.emtechhousee.emtr.Utils.Consants.CONSTANTS;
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
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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

import java.math.BigDecimal;
import java.math.RoundingMode;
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
    private final ReconStatusRepo reconStatusRepo;
    private final ObjectMapper objectMapper;

    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault());

    /** Count + amount for one status, for one GL, as of one recon date/session. */
    public record StatusAggregate(long count, BigDecimal amount) {
        public static final StatusAggregate EMPTY = new StatusAggregate(0L, BigDecimal.ZERO);
    }

    public ReconMgt findReconMgtByDateAndModuleType(Date date, ModuleType moduleType,ReconMgtStatus reconMgtStatus) {
       return reconMgtRepo.findByModuleTypeAndReconDateAndStatus(moduleType,date,reconMgtStatus).orElseThrow(()->new ResourceNotFoundException("Reconciliation for  date "+date+" not found"));
    }

    public ReconMgtStatus getReconMgtStatus(Long moduleTypeId, Date reconDate, Long sessionId) {
        ModuleSession session = sessionId != null ? moduleSessionRepository.findById(sessionId).orElse(null) : null;

        ReconMgt reconMgt = session != null
                ? reconMgtRepo.findTopByModuleTypeIdAndReconDateAndSessionOrderByCreatedAtDesc(moduleTypeId, reconDate, session)
                : reconMgtRepo.findTopByModuleTypeIdAndReconDateAndSessionIsNullOrderByCreatedAtDesc(moduleTypeId, reconDate);

        return reconMgt != null ? reconMgt.getStatus() : null;
    }


    @Transactional
    public void failStaleInProgressRuns() {
        List<ReconMgt> staleRuns = reconMgtRepo.findAllByStatus(ReconMgtStatus.IN_PROGRESS);
        if (staleRuns.isEmpty()) {
            return;
        }
        Instant now = Instant.now();
        for (ReconMgt reconMgt : staleRuns) {
            reconMgt.setStatus(ReconMgtStatus.FAILED);
            reconMgt.setEndTime(now);
            reconMgt.setSummaryMessage("Interrupted by server restart");
        }
        reconMgtRepo.saveAll(staleRuns);
        log.warn("Marked {} stale IN_PROGRESS recon_mgt row(s) as FAILED on startup", staleRuns.size());
    }

    @Transactional
    public void saveReconMgtDetails(ModuleType moduleType, List<GlMaintenance> validatedGls,
                                    Date reconDate, Instant startTime, Instant endTime, ModuleType.ProcessType processType,
                                    ReconMgtStatus status, ModuleSession session) {
        saveReconMgtDetails(moduleType, validatedGls, reconDate, startTime, endTime, processType, status, session,
                Collections.emptyMap());
    }


    @Transactional
    public void saveReconMgtDetails(ModuleType moduleType, List<GlMaintenance> validatedGls,
                                    Date reconDate, Instant startTime, Instant endTime, ModuleType.ProcessType processType,
                                    ReconMgtStatus status, ModuleSession session,
                                    Map<Long, Map<String, StatusAggregate>> glStatusCounts) {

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

        if(status == ReconMgtStatus.COMPLETED) {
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

            updateGlAnalytics(moduleType.getId(), glReconMgtList, glStatusCounts);
        }


        if (reconMgt != null) {
            glReconMgtRepo.deleteByReconMgtId(savedReconMgt.getId());
        }

        glReconMgtRepo.saveAll(glReconMgtList);
    }

    private void updateGlAnalytics(Long moduleId, List<GLReconMgt> glReconMgtList,
                                    Map<Long, Map<String, StatusAggregate>> glStatusCounts) {
        List<String> reconStatuses = new ArrayList<>(reconStatusRepo.findActiveReconStatusNamesByModuleType(moduleId));
        if (!reconStatuses.contains(CONSTANTS.MATCH)) {
            reconStatuses.add(CONSTANTS.MATCH);
        }

        for (GLReconMgt glReconMgt : glReconMgtList) {
            if (glReconMgt.getGlMaintenance() == null) {
                glReconMgt.setAnalytics("{}");
                continue;
            }
            Long glId = glReconMgt.getGlMaintenance().getId();
            Map<String, StatusAggregate> actualCounts = glStatusCounts != null
                    ? glStatusCounts.getOrDefault(glId, Collections.emptyMap())
                    : Collections.emptyMap();

            Map<String, Object> analyticsMap = new LinkedHashMap<>();
            long totalCount = 0L;
            BigDecimal totalAmount = BigDecimal.ZERO;
            for (String statusName : reconStatuses) {
                StatusAggregate agg = actualCounts.getOrDefault(statusName, StatusAggregate.EMPTY);
                if (agg.count() > 0) {
                    analyticsMap.put(statusName, Map.of("count", agg.count(), "amount", agg.amount()));
                }
                totalCount += agg.count();
                totalAmount = totalAmount.add(agg.amount());
            }

            for (Map.Entry<String, StatusAggregate> entry : actualCounts.entrySet()) {
                if (!analyticsMap.containsKey(entry.getKey()) && entry.getValue().count() > 0) {
                    analyticsMap.put(entry.getKey(), Map.of("count", entry.getValue().count(), "amount", entry.getValue().amount()));
                    totalCount += entry.getValue().count();
                    totalAmount = totalAmount.add(entry.getValue().amount());
                }
            }
            analyticsMap.put("All", Map.of("count", totalCount, "amount", totalAmount));

            try {
                glReconMgt.setAnalytics(objectMapper.writeValueAsString(analyticsMap));
            } catch (JsonProcessingException e) {
                log.warn("Failed to serialize GL analytics for glId={}: {}", glId, e.getMessage());
                glReconMgt.setAnalytics("{}");
            }
        }
    }



    @Transactional
    public void recomputeGlAnalytics(Long moduleTypeId, Long glId, Date reconDate, Long sessionId) {
        log.info("started recomputed gl analytics for module id {}, gl id {}", moduleTypeId, glId);
        ModuleSession session = sessionId != null ? moduleSessionRepository.findById(sessionId).orElse(null) : null;

        ReconMgt reconMgt = session != null
                ? reconMgtRepo.findTopByModuleTypeIdAndReconDateAndSessionOrderByCreatedAtDesc(moduleTypeId, reconDate, session)
                : reconMgtRepo.findTopByModuleTypeIdAndReconDateAndSessionIsNullOrderByCreatedAtDesc(moduleTypeId, reconDate);
        if (reconMgt == null) {
            log.warn("No ReconMgt found for moduleTypeId={}, reconDate={}, sessionId={} - skipping GL analytics recount after manual match",
                    moduleTypeId, reconDate, sessionId);
            return;
        }

        GLReconMgt glReconMgt = glReconMgtRepo.findByReconMgt_IdAndGlMaintenance_Id(reconMgt.getId(), glId).orElse(null);
        if (glReconMgt == null) {
            log.warn("No GLReconMgt found for reconMgtId={}, glId={} - skipping GL analytics recount after manual match",
                    reconMgt.getId(), glId);
            return;
        }


        long matchCount = sessionId != null
                ? dynamicAnalyticsRepository.countMatchForGlAndMatchDateAndSession(reconDate, glId, sessionId)
                : dynamicAnalyticsRepository.countMatchForGlAndMatchDate(reconDate, glId);
        BigDecimal matchAmount = sessionId != null
                ? dynamicAnalyticsRepository.sumMatchAmountForGlAndMatchDateAndSession(reconDate, glId, sessionId)
                : dynamicAnalyticsRepository.sumMatchAmountForGlAndMatchDate(reconDate, glId);
        if (matchAmount == null) matchAmount = BigDecimal.ZERO;

        List<DynamicAnalyticsRepository.StatusCount> trackerRows = sessionId != null
                ? dynamicAnalyticsRepository.countByTrackerStatusForGlAndDateAndSession(reconDate, glId, sessionId)
                : dynamicAnalyticsRepository.countByTrackerStatusForGlAndDate(reconDate, glId);

        Map<String, StatusAggregate> countsForGl = new LinkedHashMap<>();
        countsForGl.put(CONSTANTS.MATCH, new StatusAggregate(matchCount, matchAmount));
        for (DynamicAnalyticsRepository.StatusCount row : trackerRows) {
            BigDecimal amount = row.getAmount() != null ? row.getAmount() : BigDecimal.ZERO;
            countsForGl.put(row.getStatus() != null ? row.getStatus() : "Unknown", new StatusAggregate(row.getCount(), amount));
        }

        updateGlAnalytics(moduleTypeId, List.of(glReconMgt), Map.of(glId, countsForGl));
        log.info("Stopped recomputed gl analytics for module id {}, gl id {}", moduleTypeId, glId);

        glReconMgtRepo.save(glReconMgt);
    }

    /**
     * Raw GLReconMgt.analytics JSON for a single GL/date/session, or null if no ReconMgt/
     * GLReconMgt row exists yet for that scope — callers (DynamicAnalyticsService) should fall
     * back to a live query in that case, e.g. for a historical date recon was never run for.
     */
    public String getCachedGlAnalyticsJson(Long moduleTypeId, Long glId, Date reconDate, Long sessionId) {
        ModuleSession session = sessionId != null ? moduleSessionRepository.findById(sessionId).orElse(null) : null;

        ReconMgt reconMgt = session != null
                ? reconMgtRepo.findTopByModuleTypeIdAndReconDateAndSessionOrderByCreatedAtDesc(moduleTypeId, reconDate, session)
                : reconMgtRepo.findTopByModuleTypeIdAndReconDateAndSessionIsNullOrderByCreatedAtDesc(moduleTypeId, reconDate);
        if (reconMgt == null) {
            return null;
        }

        return glReconMgtRepo.findByReconMgt_IdAndGlMaintenance_Id(reconMgt.getId(), glId)
                .map(GLReconMgt::getAnalytics)
                .orElse(null);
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

        List<ReconMgtData> reconMgtDataRecords = reconPage.getContent().stream()
                .map(reconMgt -> toReconMgtData(reconMgt, glReconMgtMap))
                .toList();

        return ReconMgtRecords.builder()
                .message(reconMgtDataRecords.isEmpty() ? "Recon mgt records not found" : "Recon mgt records found")
                .status(reconMgtDataRecords.isEmpty() ? HttpStatus.NO_CONTENT.value() : HttpStatus.OK.value())
                .data(reconMgtDataRecords)
                .currentPage(reconPage.getNumber())
                .totalItems(reconPage.getTotalElements())
                .totalPages(reconPage.getTotalPages())
                .build();
    }

    private ReconMgtData toReconMgtData(ReconMgt reconMgt, Map<Long, List<GLReconMgtData>> glReconMgtMap) {
        return ReconMgtData.builder()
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
                .build();
    }

    public List<ReconMgtData> fetchLatestSuccessfulReconMgtData(Long moduleTypeId, int limit) {
        Pageable pageable = PageRequest.of(0, limit, Sort.by("reconDate").descending());
        List<ReconMgt> reconMgts = reconMgtRepo.findByModuleType_IdAndStatusOrderByReconDateDesc(moduleTypeId, ReconMgtStatus.COMPLETED, pageable);

        Map<Long, List<GLReconMgtData>> glReconMgtMap = buildGlReconMgtMap(reconMgts);

        return reconMgts.stream()
                .map(reconMgt -> toReconMgtData(reconMgt, glReconMgtMap))
                .toList();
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
                .analyticsSummary(parseGlAnalyticsSummary(glReconMgt.getAnalytics()))
                .build();
    }

    /** Per-status {count, amount, countPercentage} breakdown, parsed from a GL's cached analytics JSON. */
    private Map<String, Object> parseGlAnalyticsSummary(String rawAnalyticsJson) {
        if (rawAnalyticsJson == null) {
            return Map.of();
        }
        JsonNode root;
        try {
            root = objectMapper.readTree(rawAnalyticsJson);
        } catch (JsonProcessingException e) {
            log.warn("Failed to parse GL analytics: {}", e.getMessage());
            return Map.of();
        }

        Map<String, Long> countByStatus = new LinkedHashMap<>();
        Map<String, BigDecimal> amountByStatus = new LinkedHashMap<>();
        root.fields().forEachRemaining(entry -> {
            JsonNode value = entry.getValue();
            countByStatus.put(entry.getKey(), value.path("count").asLong(0));
            amountByStatus.put(entry.getKey(), value.path("amount").isMissingNode() ? BigDecimal.ZERO : value.path("amount").decimalValue());
        });

        long totalCount = countByStatus.getOrDefault("All", 0L);

        Map<String, Object> result = new LinkedHashMap<>();
        countByStatus.forEach((status, count) -> {
            BigDecimal amount = amountByStatus.getOrDefault(status, BigDecimal.ZERO);
            BigDecimal percentage = totalCount == 0 ? BigDecimal.ZERO
                    : BigDecimal.valueOf(count).multiply(BigDecimal.valueOf(100))
                            .divide(BigDecimal.valueOf(totalCount), 2, RoundingMode.HALF_UP);
            Map<String, Object> info = new LinkedHashMap<>();
            info.put("count", count);
            info.put("amount", amount);
            info.put("countPercentage", percentage);
            result.put(status, info);
        });
        return result;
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

    /** Latest COMPLETED ReconMgt per module, in one query instead of one round-trip per module. */
    public Map<Long, ReconMgt> fetchLatestSuccessRmgtByModules(List<Long> moduleTypeIds) {
        if (moduleTypeIds == null || moduleTypeIds.isEmpty()) {
            return Map.of();
        }

        Map<Long, ReconMgt> latestByModuleId = new HashMap<>();
        for (ReconMgt reconMgt : reconMgtRepo.findLatestByModuleTypeIdInAndStatus(moduleTypeIds, ReconMgtStatus.COMPLETED)) {
            if (reconMgt.getModuleType() == null) {
                continue;
            }
            Long moduleId = reconMgt.getModuleType().getId();
            ReconMgt existing = latestByModuleId.get(moduleId);
            // Same-date ties (rare, but possible): keep the most recently created run.
            if (existing == null || reconMgt.getId() > existing.getId()) {
                latestByModuleId.put(moduleId, reconMgt);
            }
        }
        return latestByModuleId;
    }

    /** All COMPLETED ReconMgt runs for a module within a date window (inclusive), any session. */
    public List<ReconMgt> fetchSuccessRmgtByModuleAndDateRange(Long moduleTypeId, Date startDate, Date endDate) {
        return reconMgtRepo.findByModuleType_IdAndStatusAndReconDateBetween(moduleTypeId, ReconMgtStatus.COMPLETED, startDate, endDate);
    }

    public List<GLReconMgt> fetchGlReconMgtsByReconMgtIds(List<Long> reconMgtIds) {
        if (reconMgtIds == null || reconMgtIds.isEmpty()) {
            return List.of();
        }
        return glReconMgtRepo.findAllByReconMgtIdIn(reconMgtIds);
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
       ModuleSession moduleSession= moduleSessionRepository.findById(sessionId).orElseThrow(() -> new ResourceNotFoundException("Unable to find session "+sessionId));
       return reconMgtRepo.findByModuleTypeAndStatusAndReconDateAndSession(moduleType,ReconMgtStatus.COMPLETED,reconDate,moduleSession).orElseThrow(()->new ResourceNotFoundException("Unable to find recon management record for date "+reconDate+" and session id "+sessionId));
    }
}
