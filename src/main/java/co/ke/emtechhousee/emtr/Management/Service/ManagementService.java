package co.ke.emtechhousee.emtr.Management.Service;

import co.ke.emtechhousee.emtr.Auth.Role.RoleConfig;
import co.ke.emtechhousee.emtr.Auth.User.User;
import co.ke.emtechhousee.emtr.Auth.User.UserRepository;
import co.ke.emtechhousee.emtr.Auth.policies.PoliciesService;
import co.ke.emtechhousee.emtr.Auth.policies.entities.PoliciesConfig;
import co.ke.emtechhousee.emtr.Auth.policies.jointables.PolicyRole;
import co.ke.emtechhousee.emtr.Auth.policies.repositories.PolicyRoleRepository;
import co.ke.emtechhousee.emtr.Management.DTO.AssigneeDTO;
import co.ke.emtechhousee.emtr.Management.DTO.DailyInitiationCountDTO;
import co.ke.emtechhousee.emtr.Management.DTO.ModuleInitiationStatusDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Enum.ReconMgtStatus;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Models.ReconMgt;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Repository.ReconMgtRepo;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@Slf4j
@RequiredArgsConstructor
public class ManagementService {

    private static final String INITIALIZE_RECONCILIATION_PERMISSION = "INITIALIZE_RECONCILIATION";
    private static final int TREND_WINDOW_DAYS = 30;

    private final ModuleTypeRepo moduleTypeRepo;
    private final ReconMgtRepo reconMgtRepo;
    private final PoliciesService policiesService;
    private final PolicyRoleRepository policyRoleRepository;
    private final UserRepository userRepository;

    /** Active modules that either have (initiated=true) or don't have (initiated=false) a ReconMgt run on reconDate. */
    public List<ModuleInitiationStatusDTO> getModulesByInitiationStatus(Date reconDate, boolean initiated) {
        Set<Long> initiatedModuleIds = new HashSet<>(reconMgtRepo.findModuleTypeIdsWithReconDate(reconDate));
        // ReconMgt.initiatedBy only stores a display name, not a user reference, so resolving
        // emails for initiators means matching that name back against all users once up front
        // rather than re-querying per module.
        Map<String, String> nameToEmail = initiated ? buildFullNameToEmailMap() : Map.of();

        LocalDate viewDate = reconDate.toInstant().atZone(ZoneId.systemDefault()).toLocalDate();

        return moduleTypeRepo.findAll().stream()
                .filter(moduleType -> Boolean.TRUE.equals(moduleType.getStatus()))
                .filter(moduleType -> initiatedModuleIds.contains(moduleType.getId()) == initiated)
                .map(moduleType -> {
                    LocalDate lastInitiatedDate = resolveLastInitiatedDate(moduleType.getId(), reconDate);
                    ReconMgt latestAttempt = reconMgtRepo
                            .findTopByModuleType_IdAndReconDateLessThanEqualOrderByReconDateDescCreatedAtDesc(moduleType.getId(), reconDate)
                            .orElse(null);

                    return ModuleInitiationStatusDTO.builder()
                            .moduleTypeId(moduleType.getId())
                            .moduleName(moduleType.getModuleName())
                            .reconType(moduleType.getReconType())
                            .initiated(initiated)
                            .assignedTo(initiated
                                    ? resolveInitiators(moduleType.getId(), reconDate, nameToEmail)
                                    : resolveEligibleInitiators(moduleType.getId()))
                            .lastInitiatedDate(lastInitiatedDate != null ? lastInitiatedDate.toString() : null)
                            .daysSinceLastInitiated(lastInitiatedDate != null
                                    ? ChronoUnit.DAYS.between(lastInitiatedDate, viewDate)
                                    : null)
                            .retryCount(latestAttempt != null ? latestAttempt.getRetryCount() : null)
                            .failureReason(latestAttempt != null && latestAttempt.getStatus() == ReconMgtStatus.FAILED
                                    ? latestAttempt.getSummaryMessage()
                                    : null)
                            .build();
                })
                .toList();
    }

    /** Most recent COMPLETED run's reconDate for this module on or before reconDate, or null if never run. */
    private LocalDate resolveLastInitiatedDate(Long moduleTypeId, Date reconDate) {
        return reconMgtRepo.findTopByModuleType_IdAndStatusAndReconDateLessThanEqualOrderByReconDateDesc(moduleTypeId, ReconMgtStatus.COMPLETED, reconDate)
                .map(ReconMgt::getReconDate)
                // Hibernate returns java.sql.Date for a @Temporal(DATE) field, and java.sql.Date.toInstant()
                // throws UnsupportedOperationException (it has no time-of-day component) — go via epoch millis instead.
                .map(date -> Instant.ofEpochMilli(date.getTime()).atZone(ZoneId.systemDefault()).toLocalDate())
                .orElse(null);
    }

    /** Daily initiated/not-initiated counts across active modules for the TREND_WINDOW_DAYS days ending on reconDate. */
    public List<DailyInitiationCountDTO> getInitiationTrend(Date reconDate) {
        Set<Long> activeModuleIds = moduleTypeRepo.findAll().stream()
                .filter(moduleType -> Boolean.TRUE.equals(moduleType.getStatus()))
                .map(ModuleType::getId)
                .collect(Collectors.toSet());
        int totalActive = activeModuleIds.size();

        LocalDate endDate = reconDate.toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
        List<DailyInitiationCountDTO> trend = new ArrayList<>();

        for (int offset = TREND_WINDOW_DAYS - 1; offset >= 0; offset--) {
            LocalDate day = endDate.minusDays(offset);
            Date dayAsDate = Date.from(day.atStartOfDay(ZoneId.systemDefault()).toInstant());

            Set<Long> initiatedIds = new HashSet<>(reconMgtRepo.findModuleTypeIdsWithReconDate(dayAsDate));
            initiatedIds.retainAll(activeModuleIds);
            int initiatedCount = initiatedIds.size();

            trend.add(DailyInitiationCountDTO.builder()
                    .date(day.toString())
                    .initiatedCount(initiatedCount)
                    .notInitiatedCount(totalActive - initiatedCount)
                    .build());
        }

        return trend;
    }

    /** Distinct name+email of whoever completed a ReconMgt run for this module on reconDate. */
    private List<AssigneeDTO> resolveInitiators(Long moduleTypeId, Date reconDate, Map<String, String> nameToEmail) {
        return reconMgtRepo.findByModuleType_IdAndStatusAndReconDateBetween(moduleTypeId, ReconMgtStatus.COMPLETED, reconDate, reconDate)
                .stream()
                .map(ReconMgt::getInitiatedBy)
                .filter(Objects::nonNull)
                .distinct()
                .map(name -> AssigneeDTO.builder()
                        .name(name)
                        .email(nameToEmail.get(name.toLowerCase()))
                        .build())
                .toList();
    }

    /** Name+email of users whose role grants INITIALIZE_RECONCILIATION for this module. */
    private List<AssigneeDTO> resolveEligibleInitiators(Long moduleTypeId) {
        Set<PoliciesConfig> policies = policiesService.findByModuleIdAndPermissionName(moduleTypeId, INITIALIZE_RECONCILIATION_PERMISSION);
        if (policies.isEmpty()) {
            return List.of();
        }

        Set<Long> policyIds = policies.stream().map(PoliciesConfig::getId).collect(Collectors.toSet());
        Set<RoleConfig> roles = policyRoleRepository.findByPoliciesConfig_IdIn(policyIds).stream()
                .map(PolicyRole::getRoleConfig)
                .collect(Collectors.toSet());
        if (roles.isEmpty()) {
            return List.of();
        }

        return userRepository.findByRoleConfigIn(roles).stream()
                .filter(user -> user.getEmail() != null)
                .collect(Collectors.toMap(User::getEmail, user -> user, (a, b) -> a, LinkedHashMap::new))
                .values()
                .stream()
                .map(user -> AssigneeDTO.builder()
                        .name(displayName(user))
                        .email(user.getEmail())
                        .build())
                .toList();
    }

    private Map<String, String> buildFullNameToEmailMap() {
        return userRepository.findAll().stream()
                .collect(Collectors.toMap(
                        user -> displayName(user).toLowerCase(),
                        user -> Objects.toString(user.getEmail(), ""),
                        (a, b) -> a
                ));
    }

    private String displayName(User user) {
        String fullName = String.join(" ",
                Objects.toString(user.getFirstName(), "").trim(),
                Objects.toString(user.getLastName(), "").trim()
        ).trim();
        return !fullName.isBlank() ? fullName : Objects.toString(user.getEmail(), "");
    }
}
