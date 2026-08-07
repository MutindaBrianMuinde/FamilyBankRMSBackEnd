package co.ke.emtechhousee.emtr.Utils.Analytics.dashboard;

import co.ke.emtechhousee.emtr.Auth.AuthenticationModule.utils.EntityResponse;
import co.ke.emtechhousee.emtr.Auth.Role.RoleConfig;
import co.ke.emtechhousee.emtr.Auth.Role.RoleConfigService;
import co.ke.emtechhousee.emtr.Auth.User.User;
import co.ke.emtechhousee.emtr.Auth.User.UserRepository;
import co.ke.emtechhousee.emtr.Auth.policies.entities.PoliciesConfig;
import co.ke.emtechhousee.emtr.Auth.policies.jointables.PolicyModule;
import co.ke.emtechhousee.emtr.Auth.policies.repositories.PolicyModuleRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Models.Subsidiary;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Repository.SubsidiaryConfigRepo;
import co.ke.emtechhousee.emtr.Utils.Analytics.DynamicAnalyticsRepository;
import co.ke.emtechhousee.emtr.Utils.Consants.CONSTANTS;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Models.ReconMgt;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Repository.ReconMgtRepo;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.stream.Collectors;

@Service
@Slf4j
@RequiredArgsConstructor
public class DashboardAnalyticsService {

    private final UserRepository userRepository;
    private final RoleConfigService roleConfigService;
    private final PolicyModuleRepository policyModuleRepository;
    private final ModuleTypeRepo moduleTypeRepo;
    private final GlMaintenanceRepository glMaintenanceRepository;
    private final SubsidiaryConfigRepo subsidiaryRepository;
    private final DynamicAnalyticsRepository analyticsRepository;
    private final ReconMgtRepo reconMgtRepo;

    private static final SimpleDateFormat DATE_FORMAT = new SimpleDateFormat("yyyy-MM-dd");

    /**
     * Get dashboard analytics for the logged-in user.
     * Returns summary of matched, exception, and auto reversal transactions
     * along with available filter options based on user's access rights.
     */
    public EntityResponse getDashboardAnalytics(
            Long subsidiaryId,
            Long moduleId,
            Long glAccountId,
            Date startDate,
            Date endDate,
            Date specificDate
    ) {
        EntityResponse response = new EntityResponse();
        try {
            // Get logged-in user
            String userEmail = getCurrentUserEmail();
            User user = userRepository.findByEmail(userEmail)
                    .orElseThrow(() -> new ResourceNotFoundException("User not found: " + userEmail));

            // Get user's accessible modules through role -> policies -> modules chain
            List<ModuleType> accessibleModules = getAccessibleModulesForUser(user);
            if (accessibleModules.isEmpty()) {
                response.setStatusCode(HttpStatus.OK.value());
                response.setMessage("No modules assigned to user");
                response.setEntity(buildEmptyDashboard(userEmail));
                return response;
            }

            // Get accessible module IDs
            List<Long> accessibleModuleIds = accessibleModules.stream()
                    .map(ModuleType::getId)
                    .collect(Collectors.toList());

            // Determine the recon date to use
            Date reconDate = determineReconDate(specificDate, startDate, endDate, accessibleModuleIds);

            // Apply filters to get the relevant GLs
            List<Long> glIds = resolveGlIdsWithFilters(
                    accessibleModuleIds, subsidiaryId, moduleId, glAccountId
            );

            if (glIds.isEmpty()) {
                response.setStatusCode(HttpStatus.OK.value());
                response.setMessage("No GL accounts found for the applied filters");
                response.setEntity(buildEmptyDashboard(userEmail));
                return response;
            }

            // Build the dashboard response
            DashboardAnalyticsDTO dashboard = buildDashboardResponse(
                    userEmail,
                    accessibleModules,
                    glIds,
                    reconDate,
                    startDate,
                    endDate,
                    subsidiaryId,
                    moduleId,
                    glAccountId
            );

            response.setStatusCode(HttpStatus.OK.value());
            response.setMessage("Dashboard analytics retrieved successfully");
            response.setEntity(dashboard);

        } catch (Exception e) {
            log.error("Error getting dashboard analytics: {}", e.getMessage(), e);
            response.setStatusCode(HttpStatus.INTERNAL_SERVER_ERROR.value());
            response.setMessage("Error retrieving dashboard analytics: " + e.getMessage());
        }
        return response;
    }

    /**
     * Get available filter options for the logged-in user
     */
    public EntityResponse getAvailableFilters() {
        EntityResponse response = new EntityResponse();
        try {
            String userEmail = getCurrentUserEmail();
            User user = userRepository.findByEmail(userEmail)
                    .orElseThrow(() -> new ResourceNotFoundException("User not found: " + userEmail));

            List<ModuleType> accessibleModules = getAccessibleModulesForUser(user);

            Map<String, Object> filters = new LinkedHashMap<>();
            filters.put("subsidiaries", buildSubsidiaryOptions(accessibleModules));
            filters.put("modules", buildModuleOptions(accessibleModules));
            filters.put("glAccounts", buildGlAccountOptions(accessibleModules));
            filters.put("reconDates", getAvailableReconDates(accessibleModules));

            response.setStatusCode(HttpStatus.OK.value());
            response.setMessage("Filter options retrieved successfully");
            response.setEntity(filters);

        } catch (Exception e) {
            log.error("Error getting filter options: {}", e.getMessage(), e);
            response.setStatusCode(HttpStatus.INTERNAL_SERVER_ERROR.value());
            response.setMessage("Error retrieving filter options: " + e.getMessage());
        }
        return response;
    }

    private String getCurrentUserEmail() {
        Object principal = SecurityContextHolder.getContext().getAuthentication().getPrincipal();
        if (principal instanceof User) {
            return ((User) principal).getEmail();
        } else if (principal instanceof String) {
            return (String) principal;
        }
        throw new ResourceNotFoundException("Unable to determine logged-in user");
    }

    private List<ModuleType> getAccessibleModulesForUser(User user) {
        RoleConfig roleConfig = user.getRoleConfig();
        if (roleConfig == null) {
            return Collections.emptyList();
        }

        // Get policies for the role
        List<PoliciesConfig> policies = roleConfigService.getPolicyRolesEntity(roleConfig);
        if (policies.isEmpty()) {
            return Collections.emptyList();
        }

        // Get policy IDs
        List<Long> policyIds = policies.stream()
                .map(PoliciesConfig::getId)
                .collect(Collectors.toList());

        // Get modules linked to these policies
        List<PolicyModule> policyModules = policyModuleRepository.findAllByPoliciesConfig_IdIn(policyIds);

        return policyModules.stream()
                .map(PolicyModule::getModuleType)
                .filter(Objects::nonNull)
                .filter(m -> Boolean.TRUE.equals(m.getStatus()))
                .distinct()
                .collect(Collectors.toList());
    }

    private Date determineReconDate(Date specificDate, Date startDate, Date endDate, List<Long> moduleIds) {
        // If specific date provided, use it
        if (specificDate != null) {
            return specificDate;
        }

        // If date range provided, use end date for summary
        if (endDate != null) {
            return endDate;
        }

        // Otherwise, find the latest recon date for user's modules
        return findLatestReconDateForModules(moduleIds);
    }

    private Date findLatestReconDateForModules(List<Long> moduleIds) {
        if (moduleIds == null || moduleIds.isEmpty()) {
            return new Date();
        }

        return reconMgtRepo.findLatestReconDateByModuleIds(moduleIds)
                .orElse(new Date());
    }

    private List<Long> resolveGlIdsWithFilters(
            List<Long> accessibleModuleIds,
            Long subsidiaryId,
            Long moduleId,
            Long glAccountId
    ) {
        // If specific GL account is provided, just validate and return it
        if (glAccountId != null) {
            GlMaintenance gl = glMaintenanceRepository.findById(glAccountId).orElse(null);
            if (gl != null && gl.getModuleType() != null && accessibleModuleIds.contains(gl.getModuleType().getId())) {
                return List.of(glAccountId);
            }
            return Collections.emptyList();
        }

        // Filter modules by subsidiary if provided
        List<Long> filteredModuleIds = accessibleModuleIds;
        if (subsidiaryId != null) {
            filteredModuleIds = moduleTypeRepo.findAllById(accessibleModuleIds).stream()
                    .filter(m -> m.getSubsidiary() != null && subsidiaryId.equals(m.getSubsidiary().getId()))
                    .map(ModuleType::getId)
                    .collect(Collectors.toList());
        }

        // Filter by specific module if provided
        if (moduleId != null && filteredModuleIds.contains(moduleId)) {
            filteredModuleIds = List.of(moduleId);
        }

        if (filteredModuleIds.isEmpty()) {
            return Collections.emptyList();
        }

        // Get all active GLs under the filtered modules
        return glMaintenanceRepository.findActiveGlIdsByModuleTypeIds(filteredModuleIds);
    }

    private DashboardAnalyticsDTO buildDashboardResponse(
            String userEmail,
            List<ModuleType> accessibleModules,
            List<Long> glIds,
            Date reconDate,
            Date startDate,
            Date endDate,
            Long subsidiaryId,
            Long moduleId,
            Long glAccountId
    ) {
        // Calculate overall summary statistics
        DashboardAnalyticsDTO.DashboardStatusSummary summary = calculateSummary(glIds, reconDate, startDate, endDate);

        // If using date range, don't show reconDate (use startDate/endDate instead)
        boolean useRange = startDate != null && endDate != null;

        // Build per-module summaries
        List<DashboardAnalyticsDTO.ModuleSummary> moduleSummaries = buildModuleSummaries(
                accessibleModules, reconDate, startDate, endDate, subsidiaryId, moduleId
        );

        // Build daily analytics for graph (only when date range is provided)
        List<DashboardAnalyticsDTO.DailyAnalytics> dailyAnalytics = null;
        if (useRange) {
            dailyAnalytics = buildDailyAnalytics(glIds, startDate, endDate);
        }

        return DashboardAnalyticsDTO.builder()
                .userEmail(userEmail)
                .reconDate(useRange ? null : (reconDate != null ? DATE_FORMAT.format(reconDate) : null))
                .startDate(startDate != null ? DATE_FORMAT.format(startDate) : null)
                .endDate(endDate != null ? DATE_FORMAT.format(endDate) : null)
                .summary(summary)
                .moduleSummaries(moduleSummaries)
                .dailyAnalytics(dailyAnalytics)
                .availableSubsidiaries(buildSubsidiaryOptions(accessibleModules))
                .availableModules(buildModuleOptions(accessibleModules))
                .availableGlAccounts(buildGlAccountOptions(accessibleModules))
                .availableReconDates(getAvailableReconDates(accessibleModules))
                .subsidiaryId(subsidiaryId)
                .moduleId(moduleId)
                .glAccountId(glAccountId)
                .build();
    }

    private List<DashboardAnalyticsDTO.ModuleSummary> buildModuleSummaries(
            List<ModuleType> accessibleModules,
            Date reconDate,
            Date startDate,
            Date endDate,
            Long subsidiaryId,
            Long moduleId
    ) {
        // Filter modules based on applied filters
        List<ModuleType> modulesToProcess = accessibleModules;
        
        if (subsidiaryId != null) {
            modulesToProcess = modulesToProcess.stream()
                    .filter(m -> m.getSubsidiary() != null && subsidiaryId.equals(m.getSubsidiary().getId()))
                    .collect(Collectors.toList());
        }
        
        if (moduleId != null) {
            modulesToProcess = modulesToProcess.stream()
                    .filter(m -> moduleId.equals(m.getId()))
                    .collect(Collectors.toList());
        }

        return modulesToProcess.stream()
                .map(module -> {
                    // Get GLs for this module
                    List<Long> moduleGlIds = glMaintenanceRepository.findActiveGlIdsByModuleTypeIds(List.of(module.getId()));
                    
                    if (moduleGlIds.isEmpty()) {
                        return null;
                    }

                    // Calculate summary for this module
                    DashboardAnalyticsDTO.DashboardStatusSummary moduleSummary = 
                            calculateSummary(moduleGlIds, reconDate, startDate, endDate);

                    return DashboardAnalyticsDTO.ModuleSummary.builder()
                            .moduleId(module.getId())
                            .moduleName(module.getModuleName())
                            .moduleCode(module.getReconType() != null ? module.getReconType().name() : null)
                            .subsidiaryId(module.getSubsidiary() != null ? module.getSubsidiary().getId() : null)
                            .summary(moduleSummary)
                            .build();
                })
                .filter(Objects::nonNull)
                .filter(ms -> ms.getSummary().getTotalCount() > 0) // Only include modules with data
                .collect(Collectors.toList());
    }

    private List<DashboardAnalyticsDTO.DailyAnalytics> buildDailyAnalytics(
            List<Long> glIds,
            Date startDate,
            Date endDate
    ) {
        List<DashboardAnalyticsDTO.DailyAnalytics> dailyList = new ArrayList<>();
        
        Calendar cal = Calendar.getInstance();
        cal.setTime(startDate);
        
        Calendar endCal = Calendar.getInstance();
        endCal.setTime(endDate);

        while (!cal.after(endCal)) {
            Date currentDate = cal.getTime();
            
            // Get counts for this specific day
            long matchedCount = analyticsRepository.countMatchedByDateAndGlIdsDirect(currentDate, glIds, null);
            BigDecimal matchedAmount = analyticsRepository.sumMatchedAmountByDateAndGlIdsDirect(currentDate, glIds, null);
            if (matchedAmount == null) matchedAmount = BigDecimal.ZERO;

            long autoReversalCount = analyticsRepository.countByStatusAndDateAndGlIdsDirect(currentDate, "Auto Reversal", glIds, null);
            BigDecimal autoReversalAmount = analyticsRepository.sumAmountByStatusAndDateAndGlIdsDirect(currentDate, "Auto Reversal", glIds, null);
            if (autoReversalAmount == null) autoReversalAmount = BigDecimal.ZERO;

            long totalNonMatchedCount = analyticsRepository.countAllTrackersByDateAndGlIds(currentDate, glIds, null);
            BigDecimal totalNonMatchedAmount = analyticsRepository.sumAllTrackerAmountByDateAndGlIds(currentDate, glIds, null);
            if (totalNonMatchedAmount == null) totalNonMatchedAmount = BigDecimal.ZERO;

            long exceptionCount = totalNonMatchedCount - autoReversalCount;
            BigDecimal exceptionAmount = totalNonMatchedAmount.subtract(autoReversalAmount);

            long totalCount = matchedCount + totalNonMatchedCount;
            BigDecimal totalAmount = matchedAmount.add(totalNonMatchedAmount);

            dailyList.add(DashboardAnalyticsDTO.DailyAnalytics.builder()
                    .date(DATE_FORMAT.format(currentDate))
                    .matchedCount(matchedCount)
                    .matchedAmount(matchedAmount)
                    .exceptionCount(exceptionCount)
                    .exceptionAmount(exceptionAmount)
                    .autoReversalCount(autoReversalCount)
                    .autoReversalAmount(autoReversalAmount)
                    .totalCount(totalCount)
                    .totalAmount(totalAmount)
                    .build());

            cal.add(Calendar.DATE, 1);
        }

        return dailyList;
    }

    private DashboardAnalyticsDTO.DashboardStatusSummary calculateSummary(
            List<Long> glIds,
            Date reconDate,
            Date startDate,
            Date endDate
    ) {
        // If date range is provided, use range queries; otherwise use single date
        boolean useRange = startDate != null && endDate != null;

        long matchCount;
        BigDecimal matchAmount;
        long autoReversalCount;
        BigDecimal autoReversalAmount;
        long totalNonMatchedCount;
        BigDecimal totalNonMatchedAmount;

        if (useRange) {
            // Use date range queries
            matchCount = analyticsRepository.countMatchedByDateRangeAndGlIdsDirect(startDate, endDate, glIds);
            matchAmount = analyticsRepository.sumMatchedAmountByDateRangeAndGlIdsDirect(startDate, endDate, glIds);
            if (matchAmount == null) matchAmount = BigDecimal.ZERO;

            autoReversalCount = analyticsRepository.countByStatusAndDateRangeAndGlIdsDirect(startDate, endDate, "Auto Reversal", glIds);
            autoReversalAmount = analyticsRepository.sumAmountByStatusAndDateRangeAndGlIdsDirect(startDate, endDate, "Auto Reversal", glIds);
            if (autoReversalAmount == null) autoReversalAmount = BigDecimal.ZERO;

            totalNonMatchedCount = analyticsRepository.countAllNonMatchedByDateRangeAndGlIds(startDate, endDate, glIds);
            totalNonMatchedAmount = analyticsRepository.sumAllNonMatchedAmountByDateRangeAndGlIds(startDate, endDate, glIds);
            if (totalNonMatchedAmount == null) totalNonMatchedAmount = BigDecimal.ZERO;
        } else {
            // Use single date queries
            Date effectiveDate = reconDate;

            matchCount = analyticsRepository.countMatchedByDateAndGlIdsDirect(effectiveDate, glIds, null);
            matchAmount = analyticsRepository.sumMatchedAmountByDateAndGlIdsDirect(effectiveDate, glIds, null);
            if (matchAmount == null) matchAmount = BigDecimal.ZERO;

            autoReversalCount = analyticsRepository.countByStatusAndDateAndGlIdsDirect(effectiveDate, "Auto Reversal", glIds, null);
            autoReversalAmount = analyticsRepository.sumAmountByStatusAndDateAndGlIdsDirect(effectiveDate, "Auto Reversal", glIds, null);
            if (autoReversalAmount == null) autoReversalAmount = BigDecimal.ZERO;

            totalNonMatchedCount = analyticsRepository.countAllTrackersByDateAndGlIds(effectiveDate, glIds, null);
            totalNonMatchedAmount = analyticsRepository.sumAllTrackerAmountByDateAndGlIds(effectiveDate, glIds, null);
            if (totalNonMatchedAmount == null) totalNonMatchedAmount = BigDecimal.ZERO;
        }

        // Exception = Total non-matched - Auto Reversal
        long exceptionCount = totalNonMatchedCount - autoReversalCount;
        BigDecimal exceptionAmount = totalNonMatchedAmount.subtract(autoReversalAmount);

        // Total count = matched + all non-matched (which includes auto reversal + exceptions)
        long totalCount = matchCount + totalNonMatchedCount;
        BigDecimal totalAmount = matchAmount.add(totalNonMatchedAmount);

        return DashboardAnalyticsDTO.DashboardStatusSummary.builder()
                .matched(DashboardAnalyticsDTO.StatusCount.builder()
                        .count(matchCount)
                        .amount(matchAmount)
                        .percentage(calculatePercentage(matchCount, totalCount))
                        .build())
                .exception(DashboardAnalyticsDTO.StatusCount.builder()
                        .count(exceptionCount)
                        .amount(exceptionAmount)
                        .percentage(calculatePercentage(exceptionCount, totalCount))
                        .build())
                .autoReversal(DashboardAnalyticsDTO.StatusCount.builder()
                        .count(autoReversalCount)
                        .amount(autoReversalAmount)
                        .percentage(calculatePercentage(autoReversalCount, totalCount))
                        .build())
                .totalCount(totalCount)
                .totalAmount(totalAmount)
                .build();
    }

    private String calculatePercentage(long count, long total) {
        if (total == 0) return "0.00%";
        return BigDecimal.valueOf((count * 100.0) / total)
                .setScale(2, RoundingMode.HALF_UP) + "%";
    }

    private List<DashboardAnalyticsDTO.FilterOption> buildSubsidiaryOptions(List<ModuleType> modules) {
        return modules.stream()
                .map(ModuleType::getSubsidiary)
                .filter(Objects::nonNull)
                .distinct()
                .map(sub -> DashboardAnalyticsDTO.FilterOption.builder()
                        .id(sub.getId())
                        .name(sub.getSubsidiaryName())
                        .code(sub.getSubsidiaryCode())
                        .build())
                .collect(Collectors.toList());
    }

    private List<DashboardAnalyticsDTO.FilterOption> buildModuleOptions(List<ModuleType> modules) {
        return modules.stream()
                .map(module -> DashboardAnalyticsDTO.FilterOption.builder()
                        .id(module.getId())
                        .name(module.getModuleName())
                        .code(module.getReconType() != null ? module.getReconType().name() : null)
                        .parentId(module.getSubsidiary() != null ? module.getSubsidiary().getId() : null)
                        .build())
                .collect(Collectors.toList());
    }

    private List<DashboardAnalyticsDTO.FilterOption> buildGlAccountOptions(List<ModuleType> modules) {
        List<Long> moduleIds = modules.stream().map(ModuleType::getId).collect(Collectors.toList());
        List<GlMaintenance> gls = glMaintenanceRepository.findActiveGlsByModuleTypeIds(moduleIds);

        return gls.stream()
                .map(gl -> DashboardAnalyticsDTO.FilterOption.builder()
                        .id(gl.getId())
                        .name(gl.getGlName())
                        .code(gl.getGlNumber())
                        .parentId(gl.getModuleType() != null ? gl.getModuleType().getId() : null)
                        .build())
                .collect(Collectors.toList());
    }

    private List<String> getAvailableReconDates(List<ModuleType> modules) {
        List<Long> moduleIds = modules.stream().map(ModuleType::getId).collect(Collectors.toList());
        List<Date> dates = reconMgtRepo.findDistinctReconDatesByModuleIds(moduleIds);

        return dates.stream()
                .sorted(Comparator.reverseOrder())
                .limit(30) // Last 30 dates
                .map(DATE_FORMAT::format)
                .collect(Collectors.toList());
    }

    private DashboardAnalyticsDTO buildEmptyDashboard(String userEmail) {
        return DashboardAnalyticsDTO.builder()
                .userEmail(userEmail)
                .summary(DashboardAnalyticsDTO.DashboardStatusSummary.builder()
                        .matched(DashboardAnalyticsDTO.StatusCount.builder()
                                .count(0).amount(BigDecimal.ZERO).percentage("0.00%").build())
                        .exception(DashboardAnalyticsDTO.StatusCount.builder()
                                .count(0).amount(BigDecimal.ZERO).percentage("0.00%").build())
                        .autoReversal(DashboardAnalyticsDTO.StatusCount.builder()
                                .count(0).amount(BigDecimal.ZERO).percentage("0.00%").build())
                        .totalCount(0)
                        .totalAmount(BigDecimal.ZERO)
                        .build())
                .availableSubsidiaries(Collections.emptyList())
                .availableModules(Collections.emptyList())
                .availableGlAccounts(Collections.emptyList())
                .availableReconDates(Collections.emptyList())
                .build();
    }
}
