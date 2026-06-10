package co.ke.emtechhousee.emtr.notificationengine;


import co.ke.emtechhousee.emtr.notificationengine.enums.NotificationChannel;
import co.ke.emtechhousee.emtr.notificationengine.enums.NotificationType;
import co.ke.emtechhousee.emtr.notificationengine.requests.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class NotificationServiceImpl implements NotificationService {

    private final NotificationRepository notificationRepository;


    @Override
    public void notifyLoginOtp(LoginOtpRequest request) {
        Map<String, String> vars = Map.of(
                "otp", request.getOtp(),
                "expiry", request.getExpiry()
        );
        dispatch(NotificationType.LOGIN_OTP, request.getChannel(),
                request.getToEmail(), null, request.getUserId(), null, vars);
    }

    @Override
    public void notifyPassword(PasswordRequest request) {
        Map<String, String> vars = Map.of(
                "username", request.getUsername(),
                "password", request.getPassword(),
                "appLink", request.getAppLink()
        );
        dispatch(NotificationType.PASSWORD, request.getChannel(),
                request.getToEmail(), null, request.getUserId(), null, vars);
    }

    @Override
    public void notifyPasswordReset(PasswordResetRequest request) {
        Map<String, String> vars = Map.of(
                "password", request.getPassword()
        );
        dispatch(NotificationType.PASSWORD_RESET, request.getChannel(),
                request.getToEmail(), null, request.getUserId(), null, vars);
    }

    @Override
    public void notifyPasswordForgotRequest(PasswordForgotRequest request) {
        Map<String, String> vars = Map.of(
                "otp", request.getOtp(),
                "expiry", request.getExpiry()
        );
        dispatch(NotificationType.PASSWORD_FORGOT_REQUEST, request.getChannel(),
                request.getToEmail(), null, request.getUserId(), null, vars);
    }


    @Override
    public void notifySftpFailure(SftpFailureRequest request) {
        Map<String, String> vars = Map.of(
                "resourceName", request.getResourceName(),
                "reason", request.getReason(),
                "time", request.getTime()
        );
        dispatch(NotificationType.SFTP_FAILURE, request.getChannel(),
                request.getToEmail(), request.getPolicyId(),
                request.getEntityId(), request.getInitiatedBy(), vars);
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

        dispatch(NotificationType.MAKER, request.getChannel(),
                request.getToEmail(), request.getPolicyId(),
                request.getEntityId(), request.getMakerName(), vars);
    }

    @Override
    public void notifyChecker(CheckerRequest request) {
        Map<String, String> vars = Map.of(
                "checkerName", request.getCheckerName(),
                "makerName", request.getMakerName(),
                "actionType", request.getActionType(),
                "entityName", request.getEntityName(),
                "description", request.getDescription(),
                "submittedAt", request.getSubmittedAt(),
                "appLink", request.getAppLink()
        );
        dispatch(NotificationType.CHECKER, request.getChannel(),
                request.getToEmail(), request.getPolicyId(),
                request.getEntityId(), request.getMakerName(), vars);
    }


    @Override
    public void notifyReconciliation(ReconciliationRequest request) {
        Map<String, String> vars = Map.of(
                "resourceName", request.getResourceName(),
                "totalRecords", request.getTotalRecords(),
                "matched", request.getMatched(),
                "unmatched", request.getUnmatched(),
                "exceptions", request.getExceptions(),
                "completedAt", request.getCompletedAt()
        );
        dispatch(NotificationType.RECONCILIATION, request.getChannel(),
                request.getToEmail(), request.getPolicyId(),
                request.getEntityId(), request.getInitiatedBy(), vars);
    }

    @Override
    public void notifyDataRetrieval(DataRetrievalRequest request) {
        Map<String, String> vars = Map.of(
                "resourceName", request.getResourceName(),
                "source", request.getSource(),
                "recordsRetrieved", request.getRecordsRetrieved(),
                "fileReference", request.getFileReference(),
                "retrievedAt", request.getRetrievedAt()
        );
        dispatch(NotificationType.DATARETRIEVAL, request.getChannel(),
                request.getToEmail(), request.getPolicyId(),
                request.getEntityId(), request.getInitiatedBy(), vars);
    }


    private void dispatch(NotificationType type,
                          NotificationChannel channel,
                          String toEmail,
                          String policyId,
                          String entityId,
                          String initiatedBy,
                          Map<String, String> vars) {

        if (channel == NotificationChannel.EMAIL || channel == NotificationChannel.BOTH) {
            sendEmail(toEmail, type, vars);
        }

        if (channel == NotificationChannel.IN_APP || channel == NotificationChannel.BOTH) {
            persist(type, policyId, entityId, initiatedBy);
        }
    }

    private void persist(NotificationType type, String policyId,
                         String entityId, String initiatedBy) {
        notificationRepository.save(
                NotificationEntity.builder()
                        .notificationType(type)
                        .policyId(policyId)
                        .entityId(entityId)
                        .initiatedBy(initiatedBy)
                        .build()
        );
    }

    private void sendEmail(String toEmail, NotificationType type, Map<String, String> vars) {
        // TODO: wire email sender here
        // subject  → type.getSubject()
        // body     → type.buildContent(vars)
    }
}

