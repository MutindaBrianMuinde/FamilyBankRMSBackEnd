package co.ke.emtechhousee.emtr.Utils.Analytics;

import co.ke.emtechhousee.emtr.Auth.AuthenticationModule.utils.EntityResponse;
import co.ke.emtechhousee.emtr.ReconEngine.dtos.VarianceDetailsDTO;
import co.ke.emtechhousee.emtr.ReconEngine.helperClasses.ReconHelperMethods;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.ReconEngine.branchhandler.models.ReconBranches;
import co.ke.emtechhousee.emtr.ReconEngine.branchhandler.repository.ReconBranchesRepository;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.OutstandingVarianceTrackerRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.enums.ReconType;
import co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.Repository.ReconStatusRepo;
import co.ke.emtechhousee.emtr.Summary.Service.SummaryService;
import co.ke.emtechhousee.emtr.Utils.Consants.CONSTANTS;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Models.GLReconMgt;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Models.ReconMgt;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Service.ReconMgtService;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceValidationException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

@Service
@Slf4j
@RequiredArgsConstructor
public class DynamicAnalyticsService {

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private DynamicAnalyticsRepository analyticsRepository;

    @Autowired
    private GlMaintenanceRepository glMaintenanceRepository;

    private final ModuleTypeRepo moduleTypeRepo;
    private final ReconBranchesRepository reconBranchesRepository;
    private final OutstandingVarianceTrackerRepository outstandingVarianceTrackerRepository;
    private final SummaryService summaryService;
    private final ReconHelperMethods reconHelperMethods;
    private final ReconStatusRepo reconStatusRepo;
    private final ReconMgtService reconMgtService;
    private final ObjectMapper objectMapper;
    private final ModuleStatusTrendPdfGenerator moduleStatusTrendPdfGenerator;
    private final ModuleStatusTrendExcelGenerator moduleStatusTrendExcelGenerator;

    // ─────────────────────────────────────────────────────────────────────────
    // GL ID RESOLUTION
    //
    //  moduleId   → REQUIRED.  Identifies which module to query.
    //  glMaintenanceId → OPTIONAL.
    //      - null        : return ALL active GLs under the given module
    //                      (data is aggregated at module level + per-GL breakdown)
    //      - not null    : return ONLY that GL
    //                      (data broken down for that specific GL only)
    //
    //  sessionId  → OPTIONAL, orthogonal filter applied at query level.
    //               null = all sessions included.
    // ─────────────────────────────────────────────────────────────────────────

    public List<Long> resolveGlIds(Long moduleId, Long glMaintenanceId) {
        if (moduleId == null) {
            throw new IllegalArgumentException("moduleId is required");
        }
        if (glMaintenanceId != null) {
            return List.of(glMaintenanceId);
        }
        List<Long> ids = glMaintenanceRepository
                .findActiveReconciliationGlIdsManagedUnderModuleType(moduleId);
        if (ids == null || ids.isEmpty()) {
            throw new RuntimeException("No active GL Maintenance records found for moduleId: " + moduleId);
        }
        return ids;
    }

    /**
     * Modules with credit amortization enabled never populate NewOutstandingTracker (see
     * ReconHelperMethods.keepOutstandingStatusesOnce) — only CreditAmortizationTracker — so the
     * tracker-status listing/search/excel queries need the CreditAmortizationTracker-backed
     * counterpart instead of the plain outstandingTrackers one, same as SummaryService does.
     */
    private boolean isCreditAmortizationEnabled(Long moduleId) {
        return moduleTypeRepo.findById(moduleId)
                .map(ModuleType::getCreditAmortizationEnabled)
                .map(Boolean.TRUE::equals)
                .orElse(false);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // SUMMARY  /api/v1/analytics/summary
    // ─────────────────────────────────────────────────────────────────────────

    public EntityResponse getBranchAnalyticsSummary(Date date, Long moduleId,
                                                    Long glMaintenanceId, Long sessionId,
                                                    String branchCode, String currencyCode) {
        EntityResponse response = new EntityResponse();
        try {
            String normalizedBranchCode = normalizeBranchCode(branchCode);
//            if (normalizedBranchCode == null) {
//                throw new IllegalArgumentException("branchCode is required");
//            }

            String dateStr = new SimpleDateFormat("yyyy-MM-dd").format(date);
            List<Long> glIds = resolveGlIds(moduleId, glMaintenanceId);

            List<Map<String, Object>> perGlSummaries = new ArrayList<>();
            for (Long glId : glIds) {
                perGlSummaries.add(calculateBranchSummary(dateStr, glId, sessionId, moduleId, date, normalizedBranchCode, currencyCode));
            }

            Map<String, Object> payload = new LinkedHashMap<>();
            if (glMaintenanceId != null) {
                payload.put("mode", "per_gl");
                payload.put("glBreakdown", perGlSummaries);
            } else {
                payload.put("mode", "module_aggregate");
                payload.put("aggregate", buildCombinedSummary(perGlSummaries));
                payload.put("glBreakdown", perGlSummaries);
            }

            payload.put("moduleId", moduleId);
            payload.put("branchCode", normalizedBranchCode);
            if (glMaintenanceId != null) payload.put("glMaintenanceId", glMaintenanceId);
            if (sessionId != null) payload.put("sessionId", sessionId);

            response.setStatusCode(HttpStatus.OK.value());
            response.setEntity(payload);
            response.setMessage("Branch analytics summary retrieved successfully");
        } catch (Exception e) {
            log.error("Error getting branch analytics summary: {}", e.getMessage(), e);
            response.setStatusCode(HttpStatus.INTERNAL_SERVER_ERROR.value());
            response.setMessage("Error: " + e.getMessage());
        }
        return response;
    }

    public EntityResponse getBranchRecordCounts(Date date, Long moduleId, Long glMaintenanceId, Long sessionId, String status) {
        EntityResponse response = new EntityResponse();
        try {
            List<Long> glIds = resolveGlIds(moduleId, glMaintenanceId);
            Map<String, Long> countsByBranch = analyticsRepository.countRecordsByBranch(date, glIds, status, sessionId)
                    .stream()
                    .filter(row -> row.getBranchCode() != null && !row.getBranchCode().isBlank())
                    .collect(Collectors.toMap(
                            row -> normalizeBranchCode(row.getBranchCode()),
                            DynamicAnalyticsRepository.BranchRecordCount::getRecordCount,
                            Long::sum,
                            LinkedHashMap::new
                    ));

            List<Map<String, Object>> branches = reconBranchesRepository.findByModuleTypeIdWithGls(moduleId)
                    .stream()
                    .map(branch -> buildBranchCountRow(branch, countsByBranch))
                    .sorted(Comparator.comparing(row -> Objects.toString(row.get("name"), "")))
                    .collect(Collectors.toList());

            long totalCount = branches.stream()
                    .mapToLong(row -> ((Number) row.getOrDefault("recordCount", 0L)).longValue())
                    .sum();

            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("moduleId", moduleId);
            if (glMaintenanceId != null) payload.put("glMaintenanceId", glMaintenanceId);
            if (sessionId != null) payload.put("sessionId", sessionId);
            payload.put("totalCount", totalCount);
            payload.put("branches", branches);

            response.setStatusCode(HttpStatus.OK.value());
            response.setEntity(payload);
            response.setMessage("Branch record counts retrieved successfully");
        } catch (Exception e) {
            log.error("Error getting branch record counts: {}", e.getMessage(), e);
            response.setStatusCode(HttpStatus.INTERNAL_SERVER_ERROR.value());
            response.setMessage("Error: " + e.getMessage());
        }
        return response;
    }

    private Map<String, Object> buildBranchCountRow(ReconBranches branch, Map<String, Long> countsByBranch) {
        String branchCode = normalizeBranchCode(branch.getBranchCode());
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", branch.getId());
        row.put("name", branch.getName());
        row.put("branchCode", branch.getBranchCode());
        row.put("recordCount", countsByBranch.getOrDefault(branchCode, 0L));
        return row;
    }

    public EntityResponse<Map<String, Object>> getModuleAnalyticsTrend(Long moduleId, int days, Date anchorDate) {
        EntityResponse<Map<String, Object>> response = new EntityResponse<>();

        try {
            if (moduleId == null) {
                throw new ResourceValidationException("moduleId is required");
            }

            if (days <= 0) {
                throw new ResourceValidationException("days must be greater than 0");
            }

            SimpleDateFormat dateKeyFmt = new SimpleDateFormat("yyyy-MM-dd");

            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("moduleId", moduleId);
            payload.put("days", days);

            Date endDate = anchorDate;
            if (endDate == null) {
                try {
                    endDate = reconMgtService.fetchLatestSuccessRmgtByModule(moduleId, null).getReconDate();
                } catch (ResourceNotFoundException e) {
                    payload.put("latestReconDate", null);
                    payload.put("trend", List.of());

                    response.setStatusCode(HttpStatus.OK.value());
                    response.setEntity(payload);
                    response.setMessage("No successful reconciliation found for this module");

                    return response;
                }
            }

            Calendar startCal = Calendar.getInstance();
            startCal.setTime(endDate);
            startCal.add(Calendar.DATE, -(days - 1));
            Date startDate = startCal.getTime();

            List<ReconMgt> reconMgtRows = reconMgtService.fetchSuccessRmgtByModuleAndDateRange(
                    moduleId, startDate, endDate);
            Map<String, List<ReconMgt>> reconMgtsByDateKey = reconMgtRows.stream()
                    .collect(Collectors.groupingBy(r -> dateKeyFmt.format(r.getReconDate())));

            List<Long> reconMgtIds = reconMgtRows.stream()
                    .map(ReconMgt::getId)
                    .toList();

            Map<Long, List<GLReconMgt>> glReconMgtsByReconMgtId = reconMgtService
                    .fetchGlReconMgtsByReconMgtIds(reconMgtIds)
                    .stream()
                    .collect(Collectors.groupingBy(g -> g.getReconMgt().getId()));

            List<Map<String, Object>> trend = new ArrayList<>();

            Calendar iterCal = Calendar.getInstance();
            iterCal.setTime(startDate);

            for (int i = 0; i < days; i++) {
                String dateKey = dateKeyFmt.format(iterCal.getTime());

                List<GLReconMgt> dayGlReconMgts = reconMgtsByDateKey
                        .getOrDefault(dateKey, List.of())
                        .stream()
                        .flatMap(r -> glReconMgtsByReconMgtId
                                .getOrDefault(r.getId(), List.of())
                                .stream())
                        .toList();

                Map<String, Object> dayEntry = new LinkedHashMap<>();
                dayEntry.put("date", dateKey);
                dayEntry.put("analyticsSummary", summarizeGlAnalyticsForTrend(dayGlReconMgts));

                trend.add(dayEntry);

                iterCal.add(Calendar.DATE, 1);
            }

            payload.put("latestReconDate", dateKeyFmt.format(endDate));
            payload.put("trend", trend);

            response.setStatusCode(HttpStatus.OK.value());
            response.setEntity(payload);
            response.setMessage("Module analytics trend retrieved successfully");

        } catch (ResourceValidationException e) {
            response.setStatusCode(HttpStatus.BAD_REQUEST.value());
            response.setMessage(e.getMessage());

        } catch (Exception e) {
            log.error("Error getting module analytics trend: {}", e.getMessage(), e);

            response.setStatusCode(HttpStatus.INTERNAL_SERVER_ERROR.value());
            response.setMessage("Error: " + e.getMessage());
        }

        return response;
    }

    /** Renders the same data getModuleAnalyticsTrend returns as a downloadable PDF/Excel file. */
    @SuppressWarnings("unchecked")
    public byte[] exportModuleAnalyticsTrend(Long moduleId, int days, Date anchorDate, String format) throws Exception {
        EntityResponse<Map<String, Object>> trendResponse = getModuleAnalyticsTrend(moduleId, days, anchorDate);
        if (trendResponse.getStatusCode() != HttpStatus.OK.value()) {
            throw new ResourceValidationException(trendResponse.getMessage());
        }

        Map<String, Object> payload = trendResponse.getEntity();
        List<Map<String, Object>> trend = (List<Map<String, Object>>) payload.getOrDefault("trend", List.of());

        String moduleName = moduleTypeRepo.findById(moduleId)
                .map(ModuleType::getModuleName)
                .orElse("Module " + moduleId);

        String latestReconDateStr = (String) payload.get("latestReconDate");
        LocalDate reportAnchorDate = latestReconDateStr != null
                ? LocalDate.parse(latestReconDateStr)
                : LocalDate.now();

        if ("pdf".equalsIgnoreCase(format)) {
            return moduleStatusTrendPdfGenerator.generate(moduleName, days, reportAnchorDate, trend);
        } else if ("excel".equalsIgnoreCase(format)) {
            return moduleStatusTrendExcelGenerator.generate(moduleName, days, reportAnchorDate, trend);
        }

        throw new ResourceValidationException("Invalid format '" + format + "' — expected 'pdf' or 'excel'.");
    }

    private Map<String, Object> summarizeGlAnalyticsForTrend(List<GLReconMgt> glReconMgts) {
        Map<String, Long> countByStatus = new LinkedHashMap<>();
        Map<String, BigDecimal> amountByStatus = new LinkedHashMap<>();

        for (GLReconMgt glReconMgt : glReconMgts) {
            String rawAnalytics = glReconMgt.getAnalytics();
            if (rawAnalytics == null) {
                continue;
            }
            JsonNode root;
            try {
                root = objectMapper.readTree(rawAnalytics);
            } catch (JsonProcessingException e) {
                log.warn("Failed to parse GL analytics for reconMgtId={}: {}",
                        glReconMgt.getReconMgt() != null ? glReconMgt.getReconMgt().getId() : null, e.getMessage());
                continue;
            }
            root.fields().forEachRemaining(entry -> {
                JsonNode value = entry.getValue();
                long count = value.path("count").asLong(0);
                BigDecimal amount = value.path("amount").isMissingNode() ? BigDecimal.ZERO : value.path("amount").decimalValue();
                countByStatus.merge(entry.getKey(), count, Long::sum);
                amountByStatus.merge(entry.getKey(), amount, BigDecimal::add);
            });
        }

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

    public EntityResponse getAnalyticsSummary(Date date, Long moduleId,
                                              Long glMaintenanceId, Long sessionId) {
        return getAnalyticsSummary(date, null, moduleId, glMaintenanceId, sessionId);
    }

    public EntityResponse getAnalyticsSummary(Date date, Date endDate, Long moduleId,
                                              Long glMaintenanceId, Long sessionId) {
        EntityResponse response = new EntityResponse();
        try {
            boolean isRange = endDate != null && !endDate.equals(date);
            if (isRange) {
                ModuleType moduleType = moduleTypeRepo.findById(moduleId)
                        .orElseThrow(() -> new ResourceNotFoundException("Module type not found: " + moduleId));
                if (endDate.before(date)) {
                    throw new ResourceValidationException("Start date cannot be after end date");
                }
            }

            List<Long> glIds = resolveGlIds(moduleId, glMaintenanceId);
            SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd");
            String reconDateLabel = isRange
                    ? fmt.format(date) + " to " + fmt.format(endDate)
                    : fmt.format(date);

            List<Map<String, Object>> perGlSummaries = new ArrayList<>();
            for (Long glId : glIds) {
                perGlSummaries.add(isRange
                        ? calculateSummary(reconDateLabel, glId, sessionId, moduleId, date, endDate)
                        : calculateSummary(reconDateLabel, glId, sessionId, moduleId, date));
            }

            Map<String, Object> payload = new LinkedHashMap<>();

            if (glMaintenanceId != null) {
                payload.put("mode", "per_gl");
                payload.put("glBreakdown", perGlSummaries);
            } else {
                payload.put("mode", "module_aggregate");
                payload.put("aggregate", buildCombinedSummary(perGlSummaries));
                payload.put("glBreakdown", perGlSummaries);
            }

            payload.put("moduleId", moduleId);
            if (glMaintenanceId != null) payload.put("glMaintenanceId", glMaintenanceId);
            if (sessionId        != null) payload.put("sessionId",        sessionId);
            if (isRange) {
                payload.put("startDate", fmt.format(date));
                payload.put("endDate", fmt.format(endDate));
            }

            response.setStatusCode(HttpStatus.OK.value());
            response.setEntity(payload);
            response.setMessage("Analytics summary retrieved successfully");
        } catch (ResourceValidationException | ResourceNotFoundException e) {
            response.setStatusCode(HttpStatus.BAD_REQUEST.value());
            response.setMessage(e.getMessage());
        } catch (Exception e) {
            log.error("Error getting analytics summary: {}", e.getMessage(), e);
            response.setStatusCode(HttpStatus.INTERNAL_SERVER_ERROR.value());
            response.setMessage("Error: " + e.getMessage());
        }
        return response;
    }

    private Map<String, Object> buildCombinedSummary(List<Map<String, Object>> perGlSummaries) {
        long totalCount = 0;
        BigDecimal totalAmount = BigDecimal.ZERO;
        Map<String, Long>       statusCounts  = new LinkedHashMap<>();
        Map<String, BigDecimal> statusAmounts = new LinkedHashMap<>();

        for (Map<String, Object> gl : perGlSummaries) {
            totalCount  += ((Number) gl.get("totalCount")).longValue();
            totalAmount  = totalAmount.add((BigDecimal) gl.get("totalAmount"));

            @SuppressWarnings("unchecked")
            Map<String, Map<String, Object>> breakdown =
                    (Map<String, Map<String, Object>>) gl.get("statusBreakdown");
            if (breakdown != null) {
                breakdown.forEach((status, data) -> {
                    statusCounts.merge(status, ((Number) data.get("count")).longValue(), Long::sum);
                    statusAmounts.merge(status, (BigDecimal) data.get("amount"), BigDecimal::add);
                });
            }
        }

        final long finalTotal = totalCount;
        Map<String, Map<String, Object>> combinedBreakdown = new LinkedHashMap<>();
        statusCounts.forEach((status, cnt) -> {
            Map<String, Object> info = new LinkedHashMap<>();
            info.put("count",  cnt);
            info.put("amount", statusAmounts.get(status));
            info.put("percentage", finalTotal > 0
                    ? BigDecimal.valueOf((cnt * 100.0) / finalTotal)
                               .setScale(2, RoundingMode.HALF_UP) + "%"
                    : "0%");
            combinedBreakdown.put(status, info);
        });

        Map<String, Object> combined = new LinkedHashMap<>();
        combined.put("totalCount",      totalCount);
        combined.put("totalAmount",     totalAmount);
        combined.put("statusBreakdown", combinedBreakdown);
        combined.put("distinctStatuses", combinedBreakdown.keySet());
        return combined;
    }

    private Map<String, Object> calculateBranchSummary(String reconDate,
                                                       Long glMaintenanceId,
                                                       Long sessionId,
                                                       Long moduleId,
                                                       Date date,
                                                       String branchCode,
                                                       String currencyCode) {
        Query glQuery = entityManager.createNativeQuery(
                """
                        SELECT g.gl_name, g.gl_number, g.statement_account_number,
                               (SELECT STRING_AGG(c.currency_name, ', ')
                                FROM currency c
                                JOIN gl_maintenance_currencies gmc ON c.id = gmc.currency_id
                                WHERE gmc.gl_maintenance_id = g.id) as currency_names
                        FROM gl_maintenance g
                        WHERE g.id = ?1
                        """
        );
        glQuery.setParameter(1, glMaintenanceId);
        Object[] glResult = (Object[]) glQuery.getSingleResult();

        List<Long> glIds = List.of(glMaintenanceId);
        List<String> distinctStatuses = reconStatusRepo.findActiveReconStatusNamesByModuleType(moduleId);


        long totalCount = 0;
        BigDecimal totalAmount = BigDecimal.ZERO;
        Map<String, Map<String, Object>> statusDetails = new LinkedHashMap<>();

        for (String status : distinctStatuses) {
            long count= 0;
            BigDecimal amount = null;
            if(branchCode != null){
                count = analyticsRepository
                        .countTrackerByStatusAndDateAndGlIdsAndBranchCode(date, status, glIds, branchCode, sessionId);
                amount = analyticsRepository
                        .sumTrackerAmountByStatusAndDateAndGlIdsAndBranchCode(date, status, glIds, branchCode, sessionId);
            }else {
                count = analyticsRepository
                        .countTrackerByStatusAndDateAndGlIds(date, status, glIds, sessionId);
                amount = analyticsRepository
                        .sumTrackerAmountByStatusAndDateAndGlIds(date, status, glIds, sessionId);
            }




            if (amount == null) amount = BigDecimal.ZERO;
            totalCount += count;
            totalAmount = totalAmount.add(amount);
            Map<String, Object> d = new LinkedHashMap<>();
            d.put("count", count);
            d.put("amount", amount);
            statusDetails.put(status, d);
        }

        long matchCount = analyticsRepository.countMatchesByDateAndGlIdsAndBranchCode(date, glIds, branchCode, sessionId);
        if (matchCount > 0) {
            BigDecimal matchAmount = analyticsRepository.sumMatchAmountByDateAndGlIdsAndBranchCode(date, glIds, branchCode, sessionId);
            if (matchAmount == null) matchAmount = BigDecimal.ZERO;
            totalCount += matchCount;
            totalAmount = totalAmount.add(matchAmount);
            Map<String, Object> d = new LinkedHashMap<>();
            d.put("count", matchCount);
            d.put("amount", matchAmount);
            statusDetails.put("Match", d);
        }

        final long finalTotal = totalCount;
        Map<String, Map<String, Object>> statusSummary = new LinkedHashMap<>();
        statusDetails.forEach((status, data) -> {
            long cnt = (Long) data.get("count");
            BigDecimal amt = (BigDecimal) data.get("amount");
            Map<String, Object> info = new LinkedHashMap<>();
            info.put("count", cnt);
            info.put("amount", amt);
            info.put("percentage", finalTotal > 0
                    ? BigDecimal.valueOf((cnt * 100.0) / finalTotal).setScale(2, RoundingMode.HALF_UP) + "%"
                    : "0%");
            statusSummary.put(status, info);
        });

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("glMaintenanceId", glMaintenanceId);
        summary.put("glName", glResult[0]);
        summary.put("glNumber", glResult[1]);
        summary.put("stmtAcctNumber", glResult[2]);
        summary.put("currency", glResult[3]);
        summary.put("reconDate", reconDate);
        summary.put("branchCode", branchCode);
        summary.put("totalCount", totalCount);
        summary.put("totalAmount", totalAmount);
        summary.put("statusBreakdown", statusSummary);
        summary.put("distinctStatuses", statusDetails.keySet());
        moduleTypeRepo.findById(moduleId).ifPresent(moduleType -> {
            if (Boolean.TRUE.equals(moduleType.getPostVarianceCheck())) {
                List<VarianceDetailsDTO> varianceDetailsList = outstandingVarianceTrackerRepository.findVarianceDetails(date, glMaintenanceId, branchCode, currencyCode);
                List<Map<String, Object>> varianceBreakdown = varianceDetailsList.stream()
                        .map(v -> {
                            Map<String, Object> entry = new LinkedHashMap<>();
                            entry.put("branch", v.getBranchCode());
                            entry.put("currency", v.getCurrencyCode());
                            entry.put("sourceClosingBal", v.getSourceClosingBalance());
                            entry.put("aging", summaryService.getAgeInDays(v.getReconDate(), reconHelperMethods.stringToDate(reconDate)));
                            entry.put("destinationClosingBal", v.getDestinationClosingBalance());
                            entry.put("netVariance", v.getNetVariance());
                            return entry;
                        })
                        .collect(Collectors.toList());
                summary.put("varianceBreakdown", varianceBreakdown);
            }
        });

        return summary;
    }

    private Map<String, Object> calculateSummary(String reconDate,
                                                 Long glMaintenanceId,
                                                 Long sessionId,
                                                 Long moduleId,
                                                 Date date) {
        return calculateSummary(reconDate, glMaintenanceId, sessionId, moduleId, date, null);
    }

    /** @param endDate when non-null, computes a live range summary spanning [date, endDate]
     *                 instead of a single-date one — see getAnalyticsSummary for why this
     *                 skips the GLReconMgt cache and the day-by-day-sum approach entirely. */
    private Map<String, Object> calculateSummary(String reconDate,
                                                 Long glMaintenanceId,
                                                 Long sessionId,
                                                 Long moduleId,
                                                 Date date,
                                                 Date endDate) {
        Query glQuery = entityManager.createNativeQuery(
                """
                        SELECT g.gl_name, g.gl_number, g.statement_account_number,
                               (SELECT STRING_AGG(c.currency_name, ', ')
                                FROM currency c
                                JOIN gl_maintenance_currencies gmc ON c.id = gmc.currency_id
                                WHERE gmc.gl_maintenance_id = g.id) as currency_names
                        FROM gl_maintenance g
                        WHERE g.id = ?1
                        """
        );
        glQuery.setParameter(1, glMaintenanceId);
        Object[] glResult = (Object[]) glQuery.getSingleResult();

        List<Long> glIds = List.of(glMaintenanceId);
        boolean isRange = endDate != null;

        // Get the distinct statuses recorded in the tracker on this date for this GL
        List<String> distinctStatuses = reconStatusRepo.findActiveReconStatusNamesByModuleType(moduleId);

        Map<String, Map<String, Object>> statusDetails;
        if (isRange) {
            statusDetails = computeLiveStatusDetailsForRange(date, endDate, glIds, distinctStatuses);
        } else {
            statusDetails = readCachedStatusDetails(moduleId, glMaintenanceId, date, sessionId);
            if (statusDetails == null) {
                statusDetails = computeLiveStatusDetails(date, glIds, sessionId, distinctStatuses);
            }
        }

        long totalCount = 0L;
        BigDecimal totalAmount = BigDecimal.ZERO;
        for (Map<String, Object> d : statusDetails.values()) {
            totalCount += (Long) d.get("count");
            totalAmount = totalAmount.add((BigDecimal) d.get("amount"));
        }

        final long finalTotal = totalCount;
        Map<String, Map<String, Object>> statusSummary = new LinkedHashMap<>();
        statusDetails.forEach((status, data) -> {
            long cnt       = (Long) data.get("count");
            BigDecimal amt = (BigDecimal) data.get("amount");
            Map<String, Object> info = new LinkedHashMap<>();
            info.put("count",  cnt);
            info.put("amount", amt);
            info.put("percentage", finalTotal > 0
                    ? BigDecimal.valueOf((cnt * 100.0) / finalTotal)
                               .setScale(2, RoundingMode.HALF_UP) + "%"
                    : "0%");
            statusSummary.put(status, info);
        });

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("glMaintenanceId",  glMaintenanceId);
        summary.put("glName",           glResult[0]);
        summary.put("glNumber",         glResult[1]);
        summary.put("stmtAcctNumber",   glResult[2]);
        summary.put("currency",         glResult[3]);
        summary.put("reconDate",        reconDate);
        summary.put("totalCount",       totalCount);
        summary.put("totalAmount",      totalAmount);
        summary.put("statusBreakdown",  statusSummary);
        summary.put("distinctStatuses", statusDetails.keySet());


        //For GLs with Variance Tracking — a closing-balance snapshot isn't meaningfully
        // summable across days, so it's skipped for a range rather than guessed at.

        if (!isRange) moduleTypeRepo.findById(moduleId).ifPresent(moduleType -> {
            if (Boolean.TRUE.equals(moduleType.getPostVarianceCheck())) {
                List<VarianceDetailsDTO> varianceDetailsDTOList = outstandingVarianceTrackerRepository.findByReconDateAndGlId(date, glMaintenanceId);
                List<Map<String, Object>> varianceBreakdown = varianceDetailsDTOList.stream()
                        .map(v -> {
                            Map<String, Object> entry = new LinkedHashMap<>();
                            entry.put("branch", v.getBranchCode());
                            entry.put("currency", v.getCurrencyCode());
                            entry.put("sourceClosingBal", v.getSourceClosingBalance());
                            entry.put("destinationClosingBal", v.getDestinationClosingBalance());
                            entry.put("netVariance", v.getNetVariance());
                            return entry;
                        })
                        .collect(Collectors.toList());
                summary.put("varianceBreakdown", varianceBreakdown);
            }
        });
//                outstandingVarianceTrackerRepository
//                        .findByReconDateAndGlId(date, glMaintenanceId)
//                        .ifPresent(varianceDetailsDTO -> {
//                            summary.put("sourceClosingBal", varianceDetailsDTO.getSourceClosingBalance());
//                            summary.put("destinationClosingBal", varianceDetailsDTO.getDestinationClosingBalance());
//                            summary.put("netVariance", varianceDetailsDTO.getNetVariance());
//                        });
//            }


        return summary;
    }

    /**
     * Reads {status: {count, amount}} straight off GLReconMgt.analytics (via ReconMgtService),
     * skipping the "All" total entry. Returns null (never an empty map) if no cached row exists
     * for this scope yet or the JSON fails to parse, so the caller falls back to a live query
     * instead of silently reporting a zeroed-out summary.
     */
    private Map<String, Map<String, Object>> readCachedStatusDetails(Long moduleId, Long glMaintenanceId, Date date, Long sessionId) {
        String json = reconMgtService.getCachedGlAnalyticsJson(moduleId, glMaintenanceId, date, sessionId);
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            Map<String, Map<String, Object>> raw = objectMapper.readValue(json, new TypeReference<LinkedHashMap<String, Map<String, Object>>>() {});
            Map<String, Map<String, Object>> statusDetails = new LinkedHashMap<>();
            for (Map.Entry<String, Map<String, Object>> entry : raw.entrySet()) {
                String status = entry.getKey();
                if ("All".equals(status)) continue;
                long count = toLong(entry.getValue().get("count"));
                // Match parity with the live-query path below, which only surfaces "Match" when
                // there's at least one — the cached JSON always pre-seeds it at 0.
                if (CONSTANTS.MATCH.equals(status) && count == 0) continue;
                Map<String, Object> d = new LinkedHashMap<>();
                d.put("count", count);
                d.put("amount", toBigDecimal(entry.getValue().get("amount")));
                statusDetails.put(status, d);
            }
            return statusDetails;
        } catch (Exception e) {
            log.warn("Failed to parse cached GL analytics for glId={}, reconDate={}: {} — falling back to live query",
                    glMaintenanceId, date, e.getMessage());
            return null;
        }
    }

    /** Original per-status live query path — used whenever no cached analytics are available. */
    private Map<String, Map<String, Object>> computeLiveStatusDetails(Date date, List<Long> glIds, Long sessionId, List<String> distinctStatuses) {
        Map<String, Map<String, Object>> statusDetails = new LinkedHashMap<>();

        for (String status : distinctStatuses) {
            long count = analyticsRepository
                    .countTrackerByStatusAndDateAndGlIds(date, status, glIds, sessionId);
            BigDecimal amount = analyticsRepository
                    .sumTrackerAmountByStatusAndDateAndGlIds(date, status, glIds, sessionId);
            if (amount == null) amount = BigDecimal.ZERO;
            Map<String, Object> d = new LinkedHashMap<>();
            d.put("count",  count);
            d.put("amount", amount);
            statusDetails.put(status, d);
        }

        long matchCount = analyticsRepository.countMatchesByDateAndGlIds(date, glIds, sessionId);
        if (matchCount > 0) {
            BigDecimal matchAmount = analyticsRepository.sumMatchAmountByDateAndGlIds(date, glIds, sessionId);
            if (matchAmount == null) matchAmount = BigDecimal.ZERO;
            Map<String, Object> d = new LinkedHashMap<>();
            d.put("count",  matchCount);
            d.put("amount", matchAmount);
            statusDetails.put("Match", d);
        }

        return statusDetails;
    }

    /** Range counterpart of computeLiveStatusDetails — each status/count uses a single overlap
     * query spanning [startDate, endDate] rather than looping per-date and summing, so a
     * carried-forward record is counted once for the whole range instead of once per day it
     * happened to still be outstanding. */
    private Map<String, Map<String, Object>> computeLiveStatusDetailsForRange(Date startDate, Date endDate, List<Long> glIds, List<String> distinctStatuses) {
        Map<String, Map<String, Object>> statusDetails = new LinkedHashMap<>();

        for (String status : distinctStatuses) {
            long count = analyticsRepository
                    .countTrackerByStatusAndDateRangeAndGlIds(startDate, endDate, status, glIds);
            BigDecimal amount = analyticsRepository
                    .sumTrackerAmountByStatusAndDateRangeAndGlIds(startDate, endDate, status, glIds);
            if (amount == null) amount = BigDecimal.ZERO;
            Map<String, Object> d = new LinkedHashMap<>();
            d.put("count",  count);
            d.put("amount", amount);
            statusDetails.put(status, d);
        }

        long matchCount = analyticsRepository.countMatchesByDateRangeAndGlIds(startDate, endDate, glIds);
        if (matchCount > 0) {
            BigDecimal matchAmount = analyticsRepository.sumMatchAmountByDateRangeAndGlIds(startDate, endDate, glIds);
            if (matchAmount == null) matchAmount = BigDecimal.ZERO;
            Map<String, Object> d = new LinkedHashMap<>();
            d.put("count",  matchCount);
            d.put("amount", matchAmount);
            statusDetails.put("Match", d);
        }

        return statusDetails;
    }

    private long toLong(Object value) {
        return value instanceof Number n ? n.longValue() : 0L;
    }

    private BigDecimal toBigDecimal(Object value) {
        if (value == null) return BigDecimal.ZERO;
        if (value instanceof BigDecimal bd) return bd;
        if (value instanceof Number n) return BigDecimal.valueOf(n.doubleValue());
        return new BigDecimal(value.toString());
    }

    // ─────────────────────────────────────────────────────────────────────────
    // TRANSACTIONS  /api/v1/analytics/transactions
    // ─────────────────────────────────────────────────────────────────────────

    public EntityResponse getBranchTransactionsByStatus(Date date, Long moduleId,
                                                        Long glMaintenanceId, Long sessionId,
                                                        String status, String branchCode,
                                                        Pageable pageable) {
        EntityResponse response = new EntityResponse();
        try {
            String normalizedBranchCode = normalizeBranchCode(branchCode);
            if (normalizedBranchCode == null) {
                throw new IllegalArgumentException("branchCode is required");
            }
            List<Long> glIds = resolveGlIds(moduleId, glMaintenanceId);

            String upperStatus = status.toUpperCase();
            Page<Transactions> page;
            if ("MATCH".equals(upperStatus)) {
                page = analyticsRepository.findMatchesByDateAndGlIdsAndBranchCode(date, glIds, normalizedBranchCode, sessionId, pageable);
            } else if ("ALL".equals(upperStatus) || "*".equals(status)) {
                page = analyticsRepository.findAllByDateAndGlIdsAndSessionAndBranchCode(date, glIds, normalizedBranchCode, sessionId, pageable);
            } else if (isCreditAmortizationEnabled(moduleId)) {
                page = analyticsRepository.findByCreditAmortizationTrackerDateAndGlIdsAndStatusAndBranchCode(date, glIds, status, normalizedBranchCode, pageable);
            } else {
                page = analyticsRepository.findByTrackerDateAndGlIdsAndStatusAndSessionAndBranchCode(date, glIds, status, normalizedBranchCode, sessionId, pageable);
            }

            List<TransactionDTO> dtoList = page.getContent().stream().map(this::convertToDTO).collect(Collectors.toList());
            Map<String, Object> result = new HashMap<>();
            result.put("content", dtoList);
            result.put("totalElements", page.getTotalElements());
            result.put("totalPages", page.getTotalPages());
            result.put("currentPage", page.getNumber());
            result.put("size", page.getSize());

            response.setStatusCode(HttpStatus.OK.value());
            response.setEntity(result);
            response.setMessage("Branch transactions retrieved successfully");
        } catch (Exception e) {
            log.error("Error getting branch transactions: {}", e.getMessage(), e);
            response.setStatusCode(HttpStatus.INTERNAL_SERVER_ERROR.value());
            response.setMessage("Error: " + e.getMessage());
        }
        return response;
    }

    public EntityResponse getTransactionsByStatus(Date date, Long moduleId,
                                                  Long glMaintenanceId, Long sessionId,
                                                  String status, Pageable pageable) {
        return getTransactionsByStatus(date, null, moduleId, glMaintenanceId, sessionId, status, pageable);
    }

    /** @param endDate when non-null, lists transactions touching [date, endDate] at any point
     *                 (matched within the range, or an outstanding-tracker window overlapping
     *                 it) instead of a single date — see getAnalyticsSummary for why this isn't
     *                 done by unioning per-date pages. */
    public EntityResponse getTransactionsByStatus(Date date, Date endDate, Long moduleId,
                                                  Long glMaintenanceId, Long sessionId,
                                                  String status, Pageable pageable) {
        EntityResponse response = new EntityResponse();
        try {
            boolean isRange = endDate != null && !endDate.equals(date);
            if (isRange) {
                ModuleType moduleType = moduleTypeRepo.findById(moduleId)
                        .orElseThrow(() -> new ResourceNotFoundException("Module type not found: " + moduleId));
                if (!moduleType.getReconType().supportsDateRange()) {
                    throw new ResourceValidationException("Range analytics currently only supports " +
                            ReconType.dateRangeSupportedTypes().stream().map(Enum::name).collect(Collectors.joining(", ")) +
                            " modules.");
                }
                if (endDate.before(date)) {
                    throw new ResourceValidationException("Start date cannot be after end date");
                }
            }

            List<Long> glIds = resolveGlIds(moduleId, glMaintenanceId);

            String upperStatus = status.toUpperCase();
            Page<Transactions> page;
            if (isRange) {
                if ("MATCH".equals(upperStatus)) {
                    page = analyticsRepository.findMatchesByDateRangeAndGlIds(date, endDate, glIds, pageable);
                } else if ("ALL".equals(upperStatus) || "*".equals(status)) {
                    page = analyticsRepository.findAllByDateRangeAndGlIds(date, endDate, glIds, pageable);
                } else if (isCreditAmortizationEnabled(moduleId)) {
                    page = analyticsRepository.findByCreditAmortizationTrackerDateRangeAndGlIdsAndStatus(date, endDate, glIds, status, pageable);
                } else {
                    page = analyticsRepository.findByTrackerDateRangeAndGlIdsAndStatus(date, endDate, glIds, status, pageable);
                }
            } else if ("MATCH".equals(upperStatus)) {
                page = analyticsRepository.findMatchesByDateAndGlIds(date, glIds, sessionId, pageable);
            } else if ("ALL".equals(upperStatus) || "*".equals(status)) {
                page = analyticsRepository.findAllByDateAndGlIdsAndSession(date, glIds, sessionId, pageable);
            } else if (isCreditAmortizationEnabled(moduleId)) {
                page = analyticsRepository.findByCreditAmortizationTrackerDateAndGlIdsAndStatus(date, glIds, status, pageable);
            } else {
                page = analyticsRepository.findByTrackerDateAndGlIdsAndStatusAndSession(
                        date, glIds, status, sessionId, pageable);
            }

            List<TransactionDTO> dtoList = page.getContent().stream()
                    .map(this::convertToDTO).collect(Collectors.toList());

            // Group by tranAmount so identical amounts appear consecutively,
            // with groups sorted in ascending order of amount (nulls last).
            List<TransactionDTO> grouped = dtoList.stream()
                    .collect(Collectors.groupingBy(
                            t -> t.getTranAmount() != null ? t.getTranAmount() : java.math.BigDecimal.ZERO,
                            () -> new java.util.TreeMap<>(java.math.BigDecimal::compareTo),
                            Collectors.toList()))
                    .values().stream()
                    .flatMap(List::stream)
                    .collect(Collectors.toList());

            Map<String, Object> result = new HashMap<>();
            result.put("content",       grouped);
            result.put("totalElements", page.getTotalElements());
            result.put("totalPages",    page.getTotalPages());
            result.put("currentPage",   page.getNumber());
            result.put("size",          page.getSize());

            response.setStatusCode(HttpStatus.OK.value());
            response.setEntity(result);
            response.setMessage("Transactions retrieved successfully");
        } catch (ResourceValidationException | ResourceNotFoundException e) {
            response.setStatusCode(HttpStatus.BAD_REQUEST.value());
            response.setMessage(e.getMessage());
        } catch (Exception e) {
            log.error("Error getting transactions: {}", e.getMessage(), e);
            response.setStatusCode(HttpStatus.INTERNAL_SERVER_ERROR.value());
            response.setMessage("Error: " + e.getMessage());
        }
        return response;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // TRANSACTIONS BY SOURCE  /api/v1/analytics/transactions/by-source
    // ─────────────────────────────────────────────────────────────────────────

    public EntityResponse getBranchTransactionsByStatusAndSource(Date date, Long moduleId,
                                                                 Long glMaintenanceId, Long sessionId,
                                                                 String status, SourceType sourceType,
                                                                 String branchCode,
                                                                 Pageable pageable) {
        EntityResponse response = new EntityResponse();
        try {
            String normalizedBranchCode = normalizeBranchCode(branchCode);
            if (normalizedBranchCode == null) {
                throw new IllegalArgumentException("branchCode is required");
            }
            List<Long> glIds = resolveGlIds(moduleId, glMaintenanceId);

            String upperStatus = status.toUpperCase();
            Page<Transactions> page;
            if ("MATCH".equals(upperStatus)) {
                page = analyticsRepository.findMatchesByDateAndGlIdsAndSourceAndBranchCode(date, glIds, sourceType, normalizedBranchCode, sessionId, pageable);
            } else if ("ALL".equals(upperStatus) || "*".equals(status)) {
                page = analyticsRepository.findAllByDateAndGlIdsAndSourceAndSessionAndBranchCode(date, glIds, sourceType, normalizedBranchCode, sessionId, pageable);
            } else if (isCreditAmortizationEnabled(moduleId)) {
                page = analyticsRepository.findByCreditAmortizationTrackerDateAndGlIdsAndStatusAndSourceAndBranchCode(date, glIds, status, sourceType, normalizedBranchCode, pageable);
            } else {
                page = analyticsRepository.findByTrackerDateAndGlIdsAndStatusAndSourceAndSessionAndBranchCode(date, glIds, status, sourceType, normalizedBranchCode, sessionId, pageable);
            }

            List<TransactionDTO> dtoList = page.getContent().stream().map(this::convertToDTO).collect(Collectors.toList());
            Map<String, Object> result = new HashMap<>();
            result.put("content", dtoList);
            result.put("totalElements", page.getTotalElements());
            result.put("totalPages", page.getTotalPages());
            result.put("currentPage", page.getNumber());
            result.put("size", page.getSize());

            response.setStatusCode(HttpStatus.OK.value());
            response.setEntity(result);
            response.setMessage("Branch transactions retrieved successfully");
        } catch (Exception e) {
            log.error("Error getting branch transactions by source: {}", e.getMessage(), e);
            response.setStatusCode(HttpStatus.INTERNAL_SERVER_ERROR.value());
            response.setMessage("Error: " + e.getMessage());
        }
        return response;
    }

    public EntityResponse getTransactionsByStatusAndSource(Date date, Long moduleId,
                                                           Long glMaintenanceId, Long sessionId,
                                                           String status, SourceType sourceType,
                                                           Pageable pageable) {
        EntityResponse response = new EntityResponse();
        try {
            List<Long> glIds = resolveGlIds(moduleId, glMaintenanceId);

            String upperStatus = status.toUpperCase();
            Page<Transactions> page;
            if ("MATCH".equals(upperStatus)) {
                page = analyticsRepository.findMatchesByDateAndGlIdsAndSource(date, glIds, sourceType, sessionId, pageable);
            } else if ("ALL".equals(upperStatus) || "*".equals(status)) {
                page = analyticsRepository.findAllByDateAndGlIdsAndSourceAndSession(date, glIds, sourceType, sessionId, pageable);
            } else if (isCreditAmortizationEnabled(moduleId)) {
                page = analyticsRepository.findByCreditAmortizationTrackerDateAndGlIdsAndStatusAndSource(
                        date, glIds, status, sourceType, pageable);
            } else {
                page = analyticsRepository.findByTrackerDateAndGlIdsAndStatusAndSourceAndSession(
                        date, glIds, status, sourceType, sessionId, pageable);
            }

            List<TransactionDTO> dtoList = page.getContent().stream()
                    .map(this::convertToDTO).collect(Collectors.toList());

            Map<String, Object> result = new HashMap<>();
            result.put("content",       dtoList);
            result.put("totalElements", page.getTotalElements());
            result.put("totalPages",    page.getTotalPages());
            result.put("currentPage",   page.getNumber());
            result.put("size",          page.getSize());

            response.setStatusCode(HttpStatus.OK.value());
            response.setEntity(result);
            response.setMessage("Transactions retrieved successfully");
        } catch (Exception e) {
            log.error("Error getting transactions by source: {}", e.getMessage(), e);
            response.setStatusCode(HttpStatus.INTERNAL_SERVER_ERROR.value());
            response.setMessage("Error: " + e.getMessage());
        }
        return response;
    }

    // ───────────────────────────────────────────────────────────────��─────────
    // SEARCH  /api/v1/analytics/transactions/search
    // ─────────────────────────────────────────────────────────────────────────

    public EntityResponse<?> searchBranchTransactions(Date reconDate, Long moduleId,
                                                      Long glMaintenanceId, Long sessionId,
                                                      String status, SourceType source,
                                                      String branchCode,
                                                      String search, Pageable pageable) {
        String normalizedBranchCode = normalizeBranchCode(branchCode);
        if (normalizedBranchCode == null) {
            throw new IllegalArgumentException("branchCode is required");
        }
        List<Long> glIds = resolveGlIds(moduleId, glMaintenanceId);

        String upperStatus = status.toUpperCase();
        Page<Transactions> page;
        if ("MATCH".equals(upperStatus)) {
            page = analyticsRepository.searchMatchesByDateAndGlIdsAndBranchCode(
                    reconDate, glIds, source, search, normalizedBranchCode, sessionId, pageable);
        } else if ("ALL".equals(upperStatus) || "*".equals(status)) {
            page = analyticsRepository.searchAllByDateAndGlIdsAndSourceAndSessionAndBranchCode(
                    reconDate, glIds, source, search, normalizedBranchCode, sessionId, pageable);
        } else if (isCreditAmortizationEnabled(moduleId)) {
            page = analyticsRepository.searchByCreditAmortizationTrackerDateAndGlIdsAndStatusAndSourceAndBranchCode(
                    reconDate, glIds, status, source, search, normalizedBranchCode, pageable);
        } else {
            page = analyticsRepository.searchByTrackerDateAndGlIdsAndStatusAndSourceAndSessionAndBranchCode(
                    reconDate, glIds, status, source, search, normalizedBranchCode, sessionId, pageable);
        }

        List<TransactionDTO> dtoList = page.getContent().stream().map(this::convertToDTO).collect(Collectors.toList());
        Map<String, Object> payload = new HashMap<>();
        payload.put("content", dtoList);
        payload.put("currentPage", page.getNumber());
        payload.put("totalItems", page.getTotalElements());
        payload.put("totalPages", page.getTotalPages());

        EntityResponse<Object> response = new EntityResponse<>();
        response.setStatusCode(HttpStatus.OK.value());
        response.setMessage(dtoList.isEmpty() ? "No transactions found." : "Branch transactions fetched successfully.");
        response.setEntity(payload);
        response.setReconDate(reconDate);
        return response;
    }

    private String normalizeBranchCode(String branchCode) {
        if (branchCode == null) {
            return null;
        }
        String normalized = branchCode.trim();
        return normalized.isEmpty() ? null : normalized;
    }

    public EntityResponse<?> searchTransactions(Date reconDate, Long moduleId,
                                                Long glMaintenanceId, Long sessionId,
                                                String status, SourceType source,
                                                String search, Pageable pageable) {
        List<Long> glIds = resolveGlIds(moduleId, glMaintenanceId);

        String upperStatus = status.toUpperCase();
        Page<Transactions> page;
        if ("MATCH".equals(upperStatus)) {
            page = analyticsRepository.searchMatchesByDateAndGlIds(
                    reconDate, glIds, source, search, sessionId, pageable);
        } else if ("ALL".equals(upperStatus) || "*".equals(status)) {
            page = analyticsRepository.searchAllByDateAndGlIdsAndSourceAndSession(
                    reconDate, glIds, source, search, sessionId, pageable);
        } else if (isCreditAmortizationEnabled(moduleId)) {
            page = analyticsRepository.searchByCreditAmortizationTrackerDateAndGlIdsAndStatusAndSource(
                    reconDate, glIds, status, source, search, pageable);
        } else {
            page = analyticsRepository.searchByTrackerDateAndGlIdsAndStatusAndSourceAndSession(
                    reconDate, glIds, status, source, search, sessionId, pageable);
        }

        List<TransactionDTO> dtoList = page.getContent().stream()
                .map(this::convertToDTO).collect(Collectors.toList());

        Map<String, Object> payload = new HashMap<>();
        payload.put("content",     dtoList);
        payload.put("currentPage", page.getNumber());
        payload.put("totalItems",  page.getTotalElements());
        payload.put("totalPages",  page.getTotalPages());

        EntityResponse<Object> response = new EntityResponse<>();
        response.setStatusCode(HttpStatus.OK.value());
        response.setMessage(dtoList.isEmpty() ? "No transactions found." : "Transactions fetched successfully.");
        response.setEntity(payload);
        response.setReconDate(reconDate);
        return response;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // EXCEL  /api/v1/analytics/download/excel
    // ─────────────────────────────────────────────────────────────────────────

    public byte[] generateExcelReport(Date date, Long moduleId,
                                      Long glMaintenanceId, Long sessionId,
                                      String status, String branchCode) throws Exception {


        ModuleType moduleType = moduleTypeRepo.findById(moduleId)
                .orElseThrow(() ->
                         new ResourceNotFoundException("Module type not found: " + moduleId));


        if (ReconType.DEAL_MATCHING.equals(moduleType.getReconType())) {

             String moduleName = moduleType.getModuleName();

            return generateDealMatchingExcel(date, moduleId, glMaintenanceId, sessionId, status, branchCode, moduleName);
        }


        List<Long> glIds = resolveGlIds(moduleId, glMaintenanceId);

        boolean allStatuses = "*".equals(status) || "all".equalsIgnoreCase(status);
        boolean matchStatus = "match".equalsIgnoreCase(status)
                || CONSTANTS.RESOLVED.equalsIgnoreCase(status);

        boolean creditAmortizationEnabled = isCreditAmortizationEnabled(moduleId);
        String normalizedBranchCode = normalizeBranchCode(branchCode);

        List<Transactions> transactions = fetchTransactionsForExcel(
                date,
                glIds,
                sessionId,
                status,
                normalizedBranchCode,
                allStatuses,
                matchStatus,
                creditAmortizationEnabled
        );

        if (transactions == null || transactions.isEmpty()) {
            throw new RuntimeException("No data found for the specified criteria");
        }

        boolean includeAge = CONSTANTS.EXCEPTION.equalsIgnoreCase(status);

        try (Workbook workbook = new XSSFWorkbook()) {

            CellStyle headerStyle = workbook.createCellStyle();
            Font headerFont = workbook.createFont();

            headerFont.setBold(true);
            headerStyle.setFont(headerFont);
            headerStyle.setFillForegroundColor(
                    IndexedColors.GREY_25_PERCENT.getIndex()
            );
            headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);

            List<Transactions> sourceTransactions = transactions.stream()
                    .filter(t -> t.getSource() != null
                            && "SOURCE".equalsIgnoreCase(t.getSource().name()))
                    .toList();

            List<Transactions> destinationTransactions = transactions.stream()
                    .filter(t -> t.getSource() != null
                            && "DESTINATION".equalsIgnoreCase(t.getSource().name()))
                    .toList();

            if (!sourceTransactions.isEmpty()) {
                createExcelSheet(
                        workbook,
                        "CORE",
                        sourceTransactions,
                        includeAge,
                        headerStyle,
                        date
                );
            }

            if (!destinationTransactions.isEmpty()) {
                createExcelSheet(
                        workbook,
                        "THIRDPARTY",
                        destinationTransactions,
                        includeAge,
                        headerStyle,
                        date
                );
            }

            ByteArrayOutputStream out = new ByteArrayOutputStream();
            workbook.write(out);
            return out.toByteArray();
        }
    }
    private List<Transactions> fetchTransactionsForExcel(
            Date date,
            List<Long> glIds,
            Long sessionId,
            String status,
            String branchCode,
            boolean allStatuses,
            boolean matchStatus,
            boolean creditAmortizationEnabled) {

        boolean hasBranch = branchCode != null;

        if (creditAmortizationEnabled) {
            if (status.equalsIgnoreCase(CONSTANTS.MOVEMENT) || status.equalsIgnoreCase(CONSTANTS.RESOLVED)) {
                return analyticsRepository.findByReconDateAndGlIdsAndStatusForExcel(date, glIds, status);
            }

            if (hasBranch) {
                return analyticsRepository
                        .findByCreditAmortizationTrackerDateAndGlIdsAndStatusForExcelAndBranchCode(
                                date,
                                glIds,
                                status,
                                branchCode
                        );
            }

            return analyticsRepository
                    .findByCreditAmortizationTrackerDateAndGlIdsAndStatusForExcel(
                            date,
                            glIds,
                            status
                    );
        }

        if (hasBranch) {
            if (allStatuses) {
                return analyticsRepository.findAllByDateAndGlIdsAndSessionForExcelAndBranchCode(date, glIds, sessionId, branchCode);
            }

            if (matchStatus) {
                return analyticsRepository.findMatchesByDateAndGlIdsForExcelAndBranchCode(date, glIds, sessionId, branchCode);
            }

            return analyticsRepository.findByTrackerDateAndGlIdsAndStatusForExcelAndBranchCode(date, glIds, status, sessionId, branchCode);
        }

        if (allStatuses) {
            return analyticsRepository.findAllByDateAndGlIdsAndSessionForExcel(date, glIds, sessionId);
        }

        if (matchStatus) {
            return analyticsRepository
                    .findMatchesByDateAndGlIdsForExcel(
                            date,
                            glIds,
                            sessionId
                    );
        }

        return analyticsRepository
                .findByTrackerDateAndGlIdsAndStatusForExcel(
                        date,
                        glIds,
                        status,
                        sessionId
                );
    }
    private void createExcelSheet(
            Workbook workbook,
            String sheetName,
            List<Transactions> transactions,
            boolean includeAge,
            CellStyle headerStyle,
            Date date) {

        Sheet sheet = workbook.createSheet(sheetName);

        List<String> columns =
                determineColumnsWithData(transactions, includeAge);

        createHeader(sheet.createRow(0), headerStyle, columns);

        int rowNumber = 1;

        for (Transactions transaction : transactions) {
            populateRow(
                    sheet.createRow(rowNumber++),
                    transaction,
                    columns,
                    date
            );
        }

        adjustColumnWidths(sheet, columns);
    }

    private byte[] generateDealMatchingExcel(Date date, Long moduleId, Long glMaintenanceId, Long sessionId,
                                          String status, String branchCode, String moduleName) throws Exception {

        boolean isMM = moduleName != null && moduleName.toLowerCase().contains("mm");
        // isFX is not directly needed

        List<Long> glIds = resolveGlIds(moduleId, glMaintenanceId);
        boolean allStatuses = "*".equals(status) || "all".equalsIgnoreCase(status);
        boolean matchStatus = "match".equalsIgnoreCase(status) || CONSTANTS.RESOLVED.equalsIgnoreCase(status);
        String normalizedBranchCode = normalizeBranchCode(branchCode);
        List<Transactions> transactions;

        // ----- Fetch transactions (same as before) -----
        if (normalizedBranchCode != null) {
            if (allStatuses) {
                transactions = analyticsRepository
                        .findAllByDateAndGlIdsAndSessionForExcelAndBranchCode(
                                date, glIds, sessionId, normalizedBranchCode);
            } else if (matchStatus) {
                transactions = analyticsRepository
                        .findMatchesByDateAndGlIdsForExcelAndBranchCode(
                                date, glIds, sessionId, normalizedBranchCode);
            } else {
                transactions = analyticsRepository
                        .findByTrackerDateAndGlIdsAndStatusForExcelAndBranchCode(
                                date, glIds, status, sessionId, normalizedBranchCode);
            }
        } else if (allStatuses) {
            transactions = analyticsRepository
                    .findAllByDateAndGlIdsAndSessionForExcel(
                            date, glIds, sessionId);
        } else if (matchStatus) {
            transactions = analyticsRepository
                    .findMatchesByDateAndGlIdsForExcel(
                            date, glIds, sessionId);
        } else {
            transactions = analyticsRepository
                    .findByTrackerDateAndGlIdsAndStatusForExcel(
                            date, glIds, status, sessionId);
        }

        if (transactions == null || transactions.isEmpty()) {
            throw new RuntimeException("No DEAL_MATCHING data found for the specified criteria");
        }

        Workbook workbook = new XSSFWorkbook();
        try {
            // Header style
            CellStyle headerStyle = workbook.createCellStyle();
            Font headerFont = workbook.createFont();
            headerFont.setBold(true);
            headerStyle.setFont(headerFont);
            headerStyle.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
            headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);

            // Split by source (only for sorting, but we'll combine)
            List<Transactions> thirdPartyTransactions = transactions.stream()
                    .filter(t -> t.getSource() != null && "SOURCE".equalsIgnoreCase(t.getSource().name()))
                    .toList();
            List<Transactions> destinationTransactions = transactions.stream()
                    .filter(t -> t.getSource() != null && "DESTINATION".equalsIgnoreCase(t.getSource().name()))
                    .toList();

            // Combine both sources into one list
            List<Transactions> allTransactions = new ArrayList<>();
            allTransactions.addAll(thirdPartyTransactions);
            allTransactions.addAll(destinationTransactions);

            if (allTransactions.isEmpty()) {
                throw new RuntimeException("No transactions found after filtering by source type");
            }

            // Create a single sheet
            String sheetName = isMM ? "MM Deals" : "FX Deals";
            Sheet sheet = workbook.createSheet(sheetName);

            // Create header row (uses same headers as before)
            createDealMatchingHeader(sheet.createRow(0), headerStyle, isMM);

            // Populate rows
            int rowNum = 1;
            for (Transactions transaction : allTransactions) {
                populateDealMatchingRow(sheet.createRow(rowNum++), transaction, isMM);
            }

            // Auto-size columns
            adjustDealMatchingColumnWidths(sheet, isMM);

            ByteArrayOutputStream out = new ByteArrayOutputStream();
            workbook.write(out);
            return out.toByteArray();
        } finally {
            workbook.close();
        }
    }

    /**
     * Creates the header row with 10 columns.
     * For MM: Common Ref, Party A, Party B, Value Date, Rate,
     *         Curr Lending, Amount Lending, Curr Borrowed, Amount Borrowed, Sold Date
     * For FX: Common Ref, Party A, Party B, Value Date, Rate,
     *         Curr Bought, Amount Bought, Curr Sold, Sold Amount, Sold Date
     */
    private void createDealMatchingHeader(Row headerRow, CellStyle headerStyle, boolean isMM) {

        String[] headers;

        if (isMM) {
            headers = new String[]{
                    "Common Reference",
                    "Party A",
                    "Party B",
                    "Value Date",
                    "Exchange Rate",
                    "Description",               // only for MM
                    "Curr Lending",
                    "Amount Lending",
                    "Curr Borrowed",
                    "Amount Borrowed",
                    "Sold Date"
            };
        } else {
            // FX – no Description column
            headers = new String[]{
                    "Common Reference",
                    "Party A",
                    "Party B",
                    "Value Date",
                    "Exchange Rate",
                    "Curr Bought",
                    "Amount Bought",
                    "Curr Sold",
                    "Sold Amount",
                    "Sold Date"
            };
        }

        for (int i = 0; i < headers.length; i++) {
            Cell cell = headerRow.createCell(i);
            cell.setCellValue(headers[i]);
            cell.setCellStyle(headerStyle);
        }
    }

   private void populateDealMatchingRow(Row row, Transactions t, boolean isMM) {

        // Base columns (0..4) – same for both
        // 0: Common Ref, 1: Party A, 2: Party B, 3: Value Date, 4: Exchange Rate

        // 0. Common Reference
        String commonReference = t.getRrn();
        if (commonReference == null || commonReference.isBlank()) {
            commonReference = t.getRefNum();
        }
        Cell cell = row.createCell(0);
        cell.setCellValue(commonReference != null ? commonReference : "");

        // 1. Party A
        cell = row.createCell(1);
        cell.setCellValue(t.getColumnI() != null ? t.getColumnI() : "");

        // 2. Party B
        cell = row.createCell(2);
        cell.setCellValue(t.getColumnJ() != null ? t.getColumnJ() : "");

        // 3. Value Date
        cell = row.createCell(3);
        if (t.getValueDate() != null) {
            cell.setCellValue(t.getValueDate());
            setDateFormat(cell);
        }

        // 4. Exchange Rate
        cell = row.createCell(4);
        if (t.getRate() != null) {
            cell.setCellValue(t.getRate().doubleValue());
        }

        if (isMM) {
            // -------------------- MM --------------------
            // Column 5: Description
            cell = row.createCell(5);
            String desc = t.getColumnN();
            cell.setCellValue(desc != null && !desc.isBlank() ? desc : "-");

            boolean isLending = "Lending".equalsIgnoreCase(desc);

            // Columns 6-9: Currency/Amount pairs
            // 6: Curr Lending
            cell = row.createCell(6);
            if (isLending && t.getTransactionCurrency() != null) {
                cell.setCellValue(t.getTransactionCurrency());
            } else {
                cell.setCellValue("-");
            }

            // 7: Amount Lending
            cell = row.createCell(7);
            if (isLending && t.getTranAmount() != null) {
                cell.setCellValue(t.getTranAmount().doubleValue());
            } else {
                cell.setCellValue("-");
            }

            // 8: Curr Borrowed
            cell = row.createCell(8);
            if (!isLending && t.getTransactionCurrency() != null) {
                cell.setCellValue(t.getTransactionCurrency());
            } else {
                cell.setCellValue("-");
            }

            // 9: Amount Borrowed
            cell = row.createCell(9);
            if (!isLending && t.getTranAmount() != null) {
                cell.setCellValue(t.getTranAmount().doubleValue());
            } else {
                cell.setCellValue("-");
            }

            // 10: Sold Date
            cell = row.createCell(10);
            if (t.getReconDate() != null) {
                cell.setCellValue(t.getReconDate());
                setDateFormat(cell);
            }

        } else {
            // -------------------- FX --------------------
            // No Description column; columns 5-8 are currency/amount pairs
            // 5: Curr Bought
            cell = row.createCell(5);
            cell.setCellValue(t.getTransactionCurrency() != null ? t.getTransactionCurrency() : "");

            // 6: Amount Bought
            cell = row.createCell(6);
            if (t.getFxAmount() != null) {
                cell.setCellValue(t.getFxAmount().doubleValue());
            }

            // 7: Curr Sold
            cell = row.createCell(7);
            cell.setCellValue(t.getRefCurrency() != null ? t.getRefCurrency() : "");

            // 8: Sold Amount
            cell = row.createCell(8);
            if (t.getTranAmount() != null) {
                cell.setCellValue(t.getTranAmount().doubleValue());
            }

            // 9: Sold Date
            cell = row.createCell(9);
            if (t.getReconDate() != null) {
                cell.setCellValue(t.getReconDate());
                setDateFormat(cell);
            }
        }
    }

    /** Sets date format for a cell (yyyy-MM-dd) */
    private void setDateFormat(Cell cell) {
        Workbook workbook = cell.getSheet().getWorkbook();
        CellStyle dateStyle = workbook.createCellStyle();
        CreationHelper creationHelper = workbook.getCreationHelper();
        dateStyle.setDataFormat(creationHelper.createDataFormat().getFormat("dd/MMM/yyyy"));
        cell.setCellStyle(dateStyle);
    }

   private void adjustDealMatchingColumnWidths(Sheet sheet, boolean isMM) {
        int[] widths;
        if (isMM) {
            widths = new int[]{
                25, 25, 25, 15, 15, 20,  // Description
                15, 18, 15, 18, 15
            };
        } else {
            widths = new int[]{
                25, 25, 25, 15, 15,  // FX (no Description)
                15, 18, 15, 18, 15
            };
        }
        for (int i = 0; i < widths.length; i++) {
            sheet.setColumnWidth(i, widths[i] * 256);
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // DTO Conversion
    // ─────────────────────────────────────────────────────────────────────────

    public TransactionDTO convertToDTO(Transactions t) {
        return TransactionDTO.builder()
                .id(t.getId())
                .moduleTypeId(t.getModuleTypeId())
                .rrn(t.getRrn())
                .solId(t.getSolId())
                .customerAccount(t.getCustomerAccount())
                .tranId(t.getTranId())
                .branch(t.getBranch())
                .tranDate(t.getTranDate())
                .valueDate(t.getValueDate())
                .commissionAmount(t.getCommissionAmount())
                .fxAmount(t.getFxAmount())
                .agentCode(t.getAgentCode())
                .refNum(t.getRefNum())
                .tranRemarks(t.getTranRemarks())
                .tranParticular(t.getTranParticular())
                .tranParticular2(t.getTranParticular2())
                .tranType(t.getTranType())
                .tranAmount(t.getTranAmount())
                .totalAmount(t.getTotalAmount())
                .feeAmount(t.getFeeAmount())
                .refCurrency(t.getRefCurrency())
                .accountCurrency(t.getAccountCurrency())
                .transactionCurrency(t.getTransactionCurrency())
                .rate(t.getRate())
                .channel(t.getChannel())
                .invoiceId(t.getInvoiceId())
                .consumerId(t.getConsumerId())
                .tranEventCode(t.getTranEventCode())
                .paymentTrackingId(t.getPaymentTrackingId())
                .tranStatus(t.getTranStatus())
                .statementAccount(t.getStatementAccount())
                .glAccount(t.getGlAccount())
                .phoneNumber(t.getPhoneNumber())
                .cardNumber(t.getCardNumber())

                // Added fields
                .serialNumber(t.getSerialNumber())
                .runningBalance(t.getRunningBalance())
                .lastCheckedDate(t.getLastCheckedDate())

                // Columns A–Z
                .columnA(t.getColumnA())
                .columnB(t.getColumnB())
                .columnC(t.getColumnC())
                .columnD(t.getColumnD())
                .columnE(t.getColumnE())
                .columnF(t.getColumnF())
                .columnG(t.getColumnG())
                .columnH(t.getColumnH())
                .columnI(t.getColumnI())
                .columnJ(t.getColumnJ())
                .columnK(t.getColumnK())
                .columnL(t.getColumnL())
                .columnM(t.getColumnM())
                .columnN(t.getColumnN())
                .columnO(t.getColumnO())
                .columnP(t.getColumnP())
                .columnQ(t.getColumnQ())
                .columnR(t.getColumnR())
                .columnS(t.getColumnS())
                .columnT(t.getColumnT())
                .columnU(t.getColumnU())
                .columnV(t.getColumnV())
                .columnW(t.getColumnW())
                .columnX(t.getColumnX())
                .columnY(t.getColumnY())
                .columnZ(t.getColumnZ())

                .reconDate(t.getReconDate())
                .matchDate(t.getMatchDate())
                .processedDate(t.getProcessedDate())
                .source(t.getSource() != null ? t.getSource().toString() : null)
                .status(t.getStatus())
                .isVerified(t.getIsVerified())
                .description(t.getDescription())
                .exceptionReason(t.getExceptionReason())
                .glMaintenanceId(t.getGlMaintenance() != null ? t.getGlMaintenance().getId() : null)
                .glName(t.getGlMaintenance() != null ? t.getGlMaintenance().getGlName() : null)
                .glNumber(t.getGlMaintenance() != null ? t.getGlMaintenance().getGlNumber() : null)
                .glTolerance(t.getGlMaintenance().getTolerance())
                .createdAt(t.getCreatedAt())
                .updatedAt(t.getUpdatedAt())
                .createdBy(t.getCreatedBy())
                .updatedBy(t.getUpdatedBy())
                .ageInDays(t.getAgeInDays())
                .manualMatchBatchId(t.getManualMatchBatchId())
                .correspondingManualMatchTransactionId(t.getCorrespondingManualMatchTransactionId())
                .hasManyToManyManualMatching(
                        t.getModuleType() != null && t.getModuleType().getHasManyToManyManualMatching() != null
                                ? t.getModuleType().getHasManyToManyManualMatching()
                                : (t.getGlMaintenance() != null
                                && t.getGlMaintenance().getModuleType() != null
                                && t.getGlMaintenance().getModuleType().getHasManyToManyManualMatching() != null
                                ? t.getGlMaintenance().getModuleType().getHasManyToManyManualMatching()
                                : false)
                )
                .build();
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Excel helpers
    // ─────────────────────────────────────────────────────────────────────────

    private static final Map<String, String> COLUMN_HEADERS = new LinkedHashMap<>();

    static {
        COLUMN_HEADERS.put("tranId",          "Transaction ID");
        COLUMN_HEADERS.put("rrn",             "RRN");
        COLUMN_HEADERS.put("customerAccount", "Customer Account");
        COLUMN_HEADERS.put("refNum",          "Reference Number");
        COLUMN_HEADERS.put("tranDate",        "Transaction Date");
        COLUMN_HEADERS.put("tranType",        "Transaction Type");
        COLUMN_HEADERS.put("tranAmount",      "Transaction Amount");
        COLUMN_HEADERS.put("feeAmount",       "Fee Amount");
        COLUMN_HEADERS.put("totalAmount",     "Total Amount");
        COLUMN_HEADERS.put("status",          "Status");
        COLUMN_HEADERS.put("phoneNumber",     "Phone Number");
        COLUMN_HEADERS.put("tranRemarks",     "Remarks");
        COLUMN_HEADERS.put("tranParticular",  "Particulars");
        COLUMN_HEADERS.put("description",     "Description");
        COLUMN_HEADERS.put("exceptionReason", "Exception Reason");
        COLUMN_HEADERS.put("ageInDays",       "Age (Days)");
        COLUMN_HEADERS.put("source",          "Source");
    }

    private List<String> determineColumnsWithData(List<Transactions> txns, boolean includeAge) {
        List<String> cols = new ArrayList<>();
        for (String key : COLUMN_HEADERS.keySet()) {
            if ("ageInDays".equals(key)) { if (includeAge) cols.add(key); continue; }
            boolean hasData = txns.stream().anyMatch(t -> switch (key) {
                case "tranId"          -> t.getTranId() != null;
                case "rrn"             -> t.getRrn() != null;
                case "customerAccount" -> t.getCustomerAccount() != null;
                case "refNum"          -> t.getRefNum() != null;
                case "tranDate"        -> t.getTranDate() != null;
                case "tranType"        -> t.getTranType() != null;
                case "tranAmount"      -> t.getTranAmount() != null;
                case "feeAmount"       -> t.getFeeAmount() != null;
                case "totalAmount"     -> t.getTotalAmount() != null;
                case "status"          -> t.getStatus() != null;
                case "phoneNumber"     -> t.getPhoneNumber() != null;
                case "tranRemarks"     -> t.getTranRemarks() != null;
                case "tranParticular"  -> t.getTranParticular() != null;
                case "description"     -> t.getDescription() != null;
                case "exceptionReason" -> t.getExceptionReason() != null;
                case "source"          -> t.getSource() != null;
                default                -> false;
            });
            if (hasData) cols.add(key);
        }
        return cols;
    }

    private void createHeader(Row headerRow, CellStyle style, List<String> cols) {
        for (int i = 0; i < cols.size(); i++) {
            Cell cell = headerRow.createCell(i);
            cell.setCellValue(COLUMN_HEADERS.get(cols.get(i)));
            cell.setCellStyle(style);
        }
    }

    private void adjustColumnWidths(Sheet sheet, List<String> cols) {
        for (int i = 0; i < cols.size(); i++) {
            String col = cols.get(i);
            if      ("tranParticular".equals(col)) sheet.setColumnWidth(i, 50 * 256);
            else if ("tranRemarks".equals(col))    sheet.setColumnWidth(i, 30 * 256);
            else                                   sheet.setColumnWidth(i, 15 * 256);
        }
    }

    private void populateRow(Row row, Transactions t, List<String> cols, Date reportDate) {
        for (int i = 0; i < cols.size(); i++) {
            Cell cell = row.createCell(i);
            switch (cols.get(i)) {
                case "tranId"          -> cell.setCellValue(t.getTranId());
                case "rrn"             -> cell.setCellValue(t.getRrn());
                case "customerAccount" -> cell.setCellValue(t.getCustomerAccount());
                case "refNum"          -> cell.setCellValue(t.getRefNum());
                case "tranDate"        -> {
                    if (t.getTranDate() != null) {
                        CellStyle ds = row.getSheet().getWorkbook().createCellStyle();
                        CreationHelper ch = row.getSheet().getWorkbook().getCreationHelper();
                        ds.setDataFormat(ch.createDataFormat().getFormat("yyyy-MM-dd"));
                        cell.setCellStyle(ds);
                        cell.setCellValue(t.getTranDate());
                    }
                }
                case "tranType"        -> cell.setCellValue(t.getTranType());
                case "tranAmount"      -> cell.setCellValue(t.getTranAmount()  != null ? t.getTranAmount().doubleValue()  : 0);
                case "feeAmount"       -> cell.setCellValue(t.getFeeAmount()   != null ? t.getFeeAmount().doubleValue()   : 0);
                case "totalAmount"     -> cell.setCellValue(resolveTotalAmountForExcel(t, reportDate));
                case "status"          -> cell.setCellValue(t.getStatus());
                case "phoneNumber"     -> cell.setCellValue(t.getPhoneNumber());
                case "tranRemarks"     -> cell.setCellValue(t.getTranRemarks());
                case "tranParticular"  -> cell.setCellValue(t.getTranParticular());
                case "description"     -> cell.setCellValue(t.getDescription());
                case "exceptionReason" -> cell.setCellValue(t.getExceptionReason());
                case "ageInDays"       -> cell.setCellValue(t.getAgeInDays());
                case "source"          -> cell.setCellValue(t.getSource() != null ? t.getSource().name() : "");
            }
        }
    }

    // For modules with credit amortization enabled, totalAmount here is just the
    // amortized-down remainder as of whenever this row was last touched — not useful for a
    // report pinned to a specific recon date. Use the balance the debit carried as of that
    // date instead; everything else (amortization disabled, or no originalAmount on this row,
    // e.g. credits) keeps the raw totalAmount unchanged.
    private double resolveTotalAmountForExcel(Transactions t, Date reportDate) {
        if (t.getModuleType() != null && Boolean.TRUE.equals(t.getModuleType().getCreditAmortizationEnabled())) {
            BigDecimal asOfDate = summaryService.computeOriginalAmountAsOf(t, reportDate);
            if (asOfDate != null) {
                return asOfDate.doubleValue();
            }
        }
        return t.getTotalAmount() != null ? t.getTotalAmount().doubleValue() : 0;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Legacy utility — still used by other callers
    // ─────────────────────────────────────────────────────────────────────────

    public List<Long> getGlMaintenanceIdsByModuleId(Long moduleId) {
        List<Long> ids = glMaintenanceRepository
                .findActiveReconciliationGlIdsManagedUnderModuleType(moduleId);
        if (ids == null || ids.isEmpty()) {
            throw new RuntimeException("No GL Maintenance records found for moduleId: " + moduleId);
        }
        return ids;
    }
}
