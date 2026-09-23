package co.ke.emtechhousee.emtr.Management.Service;

import co.ke.emtechhousee.emtr.Auth.Role.RoleConfig;
import co.ke.emtechhousee.emtr.Auth.User.User;
import co.ke.emtechhousee.emtr.Auth.User.UserRepository;
import co.ke.emtechhousee.emtr.Auth.policies.PoliciesService;
import co.ke.emtechhousee.emtr.Auth.policies.entities.PoliciesConfig;
import co.ke.emtechhousee.emtr.Auth.policies.jointables.PolicyRole;
import co.ke.emtechhousee.emtr.Auth.policies.repositories.PolicyRoleRepository;
import co.ke.emtechhousee.emtr.Management.DTO.AssigneeDTO;
import co.ke.emtechhousee.emtr.Management.DTO.ModuleInitiationStatusDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Enum.ReconMgtStatus;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Models.ReconMgt;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Repository.ReconMgtRepo;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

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

        return moduleTypeRepo.findAll().stream()
                .filter(moduleType -> Boolean.TRUE.equals(moduleType.getStatus()))
                .filter(moduleType -> initiatedModuleIds.contains(moduleType.getId()) == initiated)
                .map(moduleType -> ModuleInitiationStatusDTO.builder()
                        .moduleTypeId(moduleType.getId())
                        .moduleName(moduleType.getModuleName())
                        .reconType(moduleType.getReconType())
                        .initiated(initiated)
                        .assignedTo(initiated
                                ? resolveInitiators(moduleType.getId(), reconDate, nameToEmail)
                                : resolveEligibleInitiators(moduleType.getId()))
                        .build())
                .toList();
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
