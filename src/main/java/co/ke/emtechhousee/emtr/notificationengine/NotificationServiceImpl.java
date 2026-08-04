package co.ke.emtechhousee.emtr.notificationengine;


import co.ke.emtechhousee.emtr.Auth.User.User;
import co.ke.emtechhousee.emtr.Auth.User.UserRepository;
import co.ke.emtechhousee.emtr.Auth.policies.PoliciesService;
import co.ke.emtechhousee.emtr.Auth.policies.entities.PoliciesConfig;
import co.ke.emtechhousee.emtr.Auth.policies.enums.PERMISSION_CATEGORY;
import co.ke.emtechhousee.emtr.Auth.policies.jointables.PolicyModule;
import co.ke.emtechhousee.emtr.Auth.policies.jointables.PolicyPermission;
import co.ke.emtechhousee.emtr.Auth.policies.jointables.PolicyRole;
import co.ke.emtechhousee.emtr.Auth.policies.repositories.PoliciesRepository;
import co.ke.emtechhousee.emtr.Auth.policies.repositories.PolicyModuleRepository;
import co.ke.emtechhousee.emtr.Auth.policies.repositories.PolicyPermissionRepository;
import co.ke.emtechhousee.emtr.Auth.policies.repositories.PolicyRoleRepository;
import co.ke.emtechhousee.emtr.MailComponent.BaseMailService;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import co.ke.emtechhousee.emtr.notificationengine.enums.NotificationChannel;
import co.ke.emtechhousee.emtr.notificationengine.enums.NotificationType;
import co.ke.emtechhousee.emtr.notificationengine.requests.*;
import co.ke.emtechhousee.emtr.notificationengine.response.NotificationSearchResponseDto;
import jakarta.mail.MessagingException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.resource.NoResourceFoundException;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class NotificationServiceImpl implements NotificationService {

    private final NotificationRepository notificationRepository;
    private final BaseMailService baseMailService;
    private final SimpMessagingTemplate messagingTemplate;
    private final PolicyRoleRepository policyRoleRepository;
    private final UserRepository userRepository;
    private final PolicyPermissionRepository policyPermissionRepository;
    private final PolicyModuleRepository policyModuleRepository;

    private final Map<String, List<NotificationEntity>> inAppCache = new ConcurrentHashMap<>();

    @Value("${spring.mail.sender}")
    private String fromEmail;

    public Page<NotificationSearchResponseDto> searchNotificationByUserId(String email, Pageable pageable) {
        var user = userRepository.findByEmail(email).orElse(null);
        if (user == null) {
            return Page.empty(pageable);
        }

        var policyIds = policyRoleRepository.findAllByRoleConfig_Id(user.getRoleConfig().getId())
                .stream()
                .map(PolicyRole::getPoliciesConfig)
                .map(PoliciesConfig::getId)
                .collect(Collectors.toSet());

        if (policyIds.isEmpty()) {
            return Page.empty(pageable);
        }

        var permissions = policyPermissionRepository.findAllByPoliciesConfig_IdIn(policyIds.stream().toList());
        var modules = policyModuleRepository.findAllByPoliciesConfig_IdIn(policyIds.stream().toList());

        // moduleIds available per policy
        Map<Long, Set<Long>> moduleIdsByPolicy = modules.stream()
                .collect(Collectors.groupingBy(
                        pm -> pm.getPoliciesConfig().getId(),
                        Collectors.mapping(pm -> pm.getModuleType().getId(), Collectors.toSet())
                ));

        // CONFIG permission names -> matched by name only
        Set<String> configPermissionNames = new HashSet<>();

        // MODULE permission -> moduleId pairs: moduleId -> set of permission names valid for it
        Map<Long, Set<String>> moduleIdToPermissionNames = new HashMap<>();

        for (PolicyPermission pp : permissions) {
            String permName = pp.getPermission().getPermissionName(); // adjust getter to your actual field
            if (pp.getPermission().getPermissionCategory() == PERMISSION_CATEGORY.MODULE) {
                Long policyId = pp.getPoliciesConfig().getId();
                Set<Long> moduleIdsForPolicy = moduleIdsByPolicy.getOrDefault(policyId, Set.of());
                for (Long moduleId : moduleIdsForPolicy) {
                    moduleIdToPermissionNames
                            .computeIfAbsent(moduleId, k -> new HashSet<>())
                            .add(permName);
                }
            } else {
                configPermissionNames.add(permName);
            }
        }

        List<NotificationEntity> result = new ArrayList<>();

        // CONFIG notifications: matched purely by permission name, no moduleId
        if (!configPermissionNames.isEmpty()) {
            result.addAll(notificationRepository.findByPermissionInAndModuleIdIsNullOrderByNotificationTimeDesc(configPermissionNames));
        }

        // MODULE notifications: need permission AND moduleId to match together
        if (!moduleIdToPermissionNames.isEmpty()) {
            Set<Long> allModuleIds = moduleIdToPermissionNames.keySet();
            Set<String> allModulePermNames = moduleIdToPermissionNames.values().stream()
                    .flatMap(Set::stream)
                    .collect(Collectors.toSet());

            // broad fetch, then filter exact (moduleId, permission) pairs in memory
            List<NotificationEntity> candidates =
                    notificationRepository.findByPermissionInAndModuleIdInOrderByNotificationTimeDesc(allModulePermNames, allModuleIds);
            for (NotificationEntity n : candidates) {
                Set<String> validNames = moduleIdToPermissionNames.get(n.getModuleId());
                if (validNames != null && validNames.contains(n.getPermission())) {
                    result.add(n);
                }
            }
            result.addAll(notificationRepository.findByInitiatedByAndNotificationTypeOrderByNotificationTimeDesc(email, NotificationType.MAKER));
        }

        result.sort(Comparator.comparing(NotificationEntity::getNotificationTime).reversed());

        List<NotificationSearchResponseDto> dtos = result.stream()
                .map(NotificationSearchResponseDto::fromEntityToDTO)
                .toList();

        int start = (int) pageable.getOffset();
        int end = Math.min(start + pageable.getPageSize(), dtos.size());
        List<NotificationSearchResponseDto> pageContent = start >= dtos.size()
                ? List.of()
                : dtos.subList(start, end);

        return new PageImpl<>(pageContent, pageable, dtos.size());
    }


    @Override
    public NotificationSearchResponseDto getNotificationById(Long notificationId) {
        var entity = notificationRepository.findById(notificationId).orElseThrow(() -> new
                ResourceNotFoundException("Notification not found"));

        return NotificationSearchResponseDto.fromEntityToDTO(entity);

    }

    @Override
    public void notifyLoginOtp(LoginOtpRequest request) {
        Map<String, String> vars = Map.of(
                "otp", request.getOtp(),
                "expiry", request.getExpiry()
        );
        dispatch(request, NotificationType.LOGIN_OTP, request.getChannel(),
                request.getPermissionName(), null, request.getUserId(), null, vars);
    }

    @Override
    public void notifyPassword(PasswordRequest request) {
        Map<String, String> vars = Map.of(
                "username", request.getUsername(),
                "password", request.getPassword(),
                "appLink", request.getAppLink()
        );
        dispatch(request, NotificationType.PASSWORD, request.getChannel(),
                request.getPermissionName(), null, request.getUserId(), null, vars);
    }

    @Override
    public void notifyPasswordReset(PasswordResetRequest request) {
        Map<String, String> vars = Map.of(
                "password", request.getPassword()
        );
        dispatch(request, NotificationType.PASSWORD_RESET, request.getChannel(),
                request.getPermissionName(), null, request.getUserId(), null, vars);
    }

    @Override
    public void notifyPasswordForgotRequest(PasswordForgotRequest request) {
        Map<String, String> vars = Map.of(
                "otp", request.getOtp(),
                "expiry", request.getExpiry()
        );
        dispatch(request, NotificationType.PASSWORD_FORGOT_REQUEST, request.getChannel(),
                request.getPermissionName(), null, request.getUserId(), null, vars);
    }


    @Override
    public void notifySftpFailure(SftpFailureRequest request) {
        Map<String, String> vars = Map.of(
                "resourceName", request.getEntityName(),
                "reason", request.getReason(),
                "time", request.getTime()
        );
        dispatch(request, NotificationType.SFTP_FAILURE, request.getChannel(),
                request.getPermissionName(), request.getModuleId(),
                request.getEntityId(), request.getInitiatedBy(), vars);
    }

    @Override
    public void notifyChecker(CheckerRequest request) {
        Map<String, String> vars = Map.of(
                "permissionName", Objects.toString(request.getPermissionName(), ""),
                "makerName", Objects.toString(request.getMakerName(), ""),
                "actionType", Objects.toString(request.getActionType(), ""),
                "entityName", Objects.toString(request.getEntityName(), ""),
                "description", Objects.toString(request.getDescription(), ""),
                "submittedAt", Objects.toString(request.getSubmittedAt(), ""),
                "appLink", Objects.toString(request.getAppLink(), "")
        );
        dispatch(request, NotificationType.CHECKER, request.getChannel(),
                request.getPermissionName(), request.getModuleId(),
                request.getEntityId(), request.getMakerName(), vars);
    }

    @Override
    public void notifyMaker(MakerRequest request) {
        Map<String, String> vars = new HashMap<>();
        vars.put("makerName", request.getMakerName());
        vars.put("checkerName", request.getCheckerName());
        vars.put("status", request.getStatus());
        vars.put("actionType", request.getActionType());
        vars.put("entityName", request.getEntityName());
        vars.put("remarks", request.getRemarks());
        vars.put("reviewedAt", request.getReviewedAt());

        request.setOutcome(request.getStatus());  // persist approval outcome

        dispatch(request, NotificationType.MAKER, request.getChannel(),
                request.getPermissionName(), request.getModuleId(),
                request.getEntityId(), request.getMakerName(), false, vars);
    }


    @Override
    public void notifyReconciliation(ReconciliationRequest request) {
        Map<String, String> vars = Map.of(
                "resourceName", request.getEntityName(),
                "totalRecords", request.getTotalRecords(),
                "matched", request.getMatched(),
                "unmatched", request.getUnmatched(),
                "exceptions", request.getExceptions(),
                "completedAt", request.getCompletedAt()
        );
        dispatch(request, NotificationType.RECONCILIATION, request.getChannel(),
                request.getPermissionName(), request.getModuleId(),
                request.getEntityId(), request.getInitiatedBy(), vars);
    }

    @Override
    public void notifyDataRetrieval(DataRetrievalRequest request) {
        Map<String, String> vars = Map.of(
                "resourceName", request.getEntityName(),
                "source", request.getSource(),
                "recordsRetrieved", request.getRecordsRetrieved(),
                "fileReference", request.getFileReference(),
                "retrievedAt", request.getRetrievedAt()
        );
        dispatch(request, NotificationType.DATARETRIEVAL, request.getChannel(),
                request.getPermissionName(), request.getModuleId(),
                request.getEntityId(), request.getInitiatedBy(), vars);
    }


    private void dispatch(BaseNotificationRequest request, NotificationType type,
                          NotificationChannel channel,
                          String permissionName,
                          Long moduleId,
                          String entityId,
                          String initiatedBy,
                          Boolean policyDetermined,
                          Map<String, String> vars) {

        CompletableFuture.runAsync(() -> {
            if (channel == NotificationChannel.EMAIL || channel == NotificationChannel.BOTH) {
                log.info("channel type {}", channel);
                if (policyDetermined) {
                    var listOfEmails = getSetOfEmailsFromPolicIes(
                            findByModuleIdAndPermissionName(moduleId, permissionName));
                    sendEmailList(listOfEmails, type, vars);
                    log.warn("sent emails");
                } else {
                    sendEmail(initiatedBy, type, vars);
                }
            }
            log.info("Before IN_APP");
            if (channel == NotificationChannel.IN_APP || channel == NotificationChannel.BOTH) {
                log.warn("Saving instance {}", request.getClass().getName());

                if (request instanceof BusinessNotificationRequest business) {
                    log.info("YES - BusinessNotificationRequest");
                    NotificationEntity saved = persist(type, business);
                    pushToWebSocket(business.getInitiatedBy(), saved);
                    pushToCache(business.getInitiatedBy(), saved);
                }
            }
        });
    }

    private void dispatch(BaseNotificationRequest request, NotificationType type,
                          NotificationChannel channel,
                          String permissionName,
                          Long moduleId,
                          String entityId,
                          String initiatedBy,

                          Map<String, String> vars) {

        CompletableFuture.runAsync(() -> {
            if (channel == NotificationChannel.EMAIL || channel == NotificationChannel.BOTH) {

                log.info("channel type {}", channel);
                var listOfEmails = getSetOfEmailsFromPolicIes(
                        findByModuleIdAndPermissionName(moduleId, permissionName));
                sendEmailList(listOfEmails, type, vars);
                log.warn("sent emails");


            }
            log.info("Before IN_APP");
            if (channel == NotificationChannel.IN_APP || channel == NotificationChannel.BOTH) {
                log.info("Saving instance {}", request.getClass().getName());

                if (request instanceof BusinessNotificationRequest business) {
                    log.info("YES - BusinessNotificationRequest");


                    NotificationEntity saved = persist(type, business);
                    Set<PoliciesConfig> policies = findByModuleIdAndPermissionName(moduleId, permissionName);
                    pushToRoleWebSocket(policies, saved);

                }
            }
        });
    }

    private NotificationEntity persist(NotificationType type,
                                       BusinessNotificationRequest request) {
        return notificationRepository.save(
                NotificationEntity.builder()
                        .notificationType(type)
                        .moduleId(request.getModuleId())
                        .entityId(request.getEntityId())
                        .initiatedBy(request.getInitiatedBy())
                        .permission(request.getPermissionName())
                        .actionType(request.getActionType())
                        .entityName(request.getEntityName())
                        .navigation(request.getActionType())
                        .outcome(request.getOutcome())
                        .build()
        );
    }

    private void sendEmailList(Set<String> toEmail, NotificationType type, Map<String, String> vars) {
        try {
            baseMailService.sendEmailFormattedList(toEmail, type.getSubject(), type.buildContent(vars), type);

        } catch (MessagingException e) {
//            log.error("error while sending {}",e.getMessage());
            e.printStackTrace();
//            throw new RuntimeException(e);
        }
    }


    private void sendEmail(String toEmail, NotificationType type, Map<String, String> vars) {
        try {
            baseMailService.sendEmailFormatted(toEmail, type.getSubject(), type.buildContent(vars), type);
        } catch (MessagingException e) {
            throw new RuntimeException(e);
        }
    }

    private void pushToWebSocket(String email, NotificationEntity entity) {
        log.info("Publishing to topic: /topic/notifications/{} and entity {}", email,entity.toString());
        messagingTemplate.convertAndSend("/topic/notifications/" + email, NotificationSearchResponseDto.fromEntityToDTO(entity));
    }

    private void pushToRoleWebSocket(Set<PoliciesConfig> policiesConfigs, NotificationEntity entity) {
        List<PolicyRole> policyRoles = policyRoleRepository.findByPoliciesConfig_IdIn(
                policiesConfigs.stream().map(PoliciesConfig::getId).collect(Collectors.toSet()));
        policyRoles.stream()
                .map(pr -> pr.getRoleConfig().getName())
                .distinct()
                .forEach(roleName -> {
                messagingTemplate.convertAndSend("/topic/notifications/role/" + roleName, NotificationSearchResponseDto.fromEntityToDTO(entity));
                log.warn("/topic/notifications/role/" + roleName, entity);
                });
    }

    private void pushToCache(String userId, NotificationEntity entity) {
        inAppCache
                .computeIfAbsent(userId, k -> new CopyOnWriteArrayList<>())
                .add(0, entity);
    }

    public List<NotificationEntity> getCachedForUser(String userId) {
        return inAppCache.getOrDefault(userId, Collections.emptyList());
    }

    public void evictUserCache(String userId) {
        inAppCache.remove(userId);
    }

    public Set<String> getSetOfEmailsFromPolicIes(Set<PoliciesConfig> policiesConfigs) {
        log.warn("getSetOfEmailsFromPolicies policies config " + policiesConfigs);
        List<PolicyRole> policyRoleList = policyRoleRepository.findByPoliciesConfig_IdIn(policiesConfigs.stream()
                .map(PoliciesConfig::getId).collect(Collectors.toSet()));
        log.warn("getSetOfEmailsFromPolicies policies role list   " + policyRoleList);
        var roles = policyRoleList.stream().map(PolicyRole::getRoleConfig).collect(Collectors.toSet());
        log.warn("getSetOfEmailsFromPolicies policies roles " + roles);
        List<User> users = userRepository.findByRoleConfigIn(roles);
        log.warn("Found {}", users.size());
        if (!users.isEmpty()) {

            var userSetEmail = users.stream().map(User::getEmail).collect(Collectors.toSet());
            log.warn("getSetOfEmailsFromPolicies policies user set " + userSetEmail);
            return userSetEmail;
        } else {
            return null;
        }
    }

    public Set<PoliciesConfig> findByModuleIdAndPermissionName(Long moduleId, String permissionName) {

        if (moduleId != null) {
            List<PolicyModule> policyModules = policyModuleRepository.findAllByModuleType_Id(moduleId);

            Set<PoliciesConfig> policiesConfigs = policyModules.stream().map(PolicyModule::getPoliciesConfig).collect(Collectors.toSet());
            return policyPermissionRepository.findAllByPoliciesConfig_IdIn(policiesConfigs.stream().map(PoliciesConfig::
                            getId).toList())
                    .stream()
                    .filter(pm -> pm.getPermission().getPermissionName().equals(permissionName))
                    .map(PolicyPermission::getPoliciesConfig).collect(Collectors.toSet());
        } else {
            return policyPermissionRepository.findAllByPermissionPermissionName(permissionName).stream().map(PolicyPermission::
                    getPoliciesConfig).collect(Collectors.toSet());

        }

    }

}

