package co.ke.emtechhousee.emtr.notificationengine;

import co.ke.emtechhousee.emtr.notificationengine.enums.NotificationChannel;
import co.ke.emtechhousee.emtr.notificationengine.enums.NotificationType;
import co.ke.emtechhousee.emtr.notificationengine.requests.*;
import co.ke.emtechhousee.emtr.notificationengine.response.NotificationSearchResponseDto;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.Map;

public interface NotificationService {
     Page<NotificationSearchResponseDto> searchNotificationByUserId(String email, Pageable pageable);

    NotificationSearchResponseDto getNotificationById(Long notificationId);

    void notifyLoginOtp(LoginOtpRequest request);

    void notifyPassword(PasswordRequest request);

    void notifyPasswordReset(PasswordResetRequest request);

    void notifyPasswordForgotRequest(PasswordForgotRequest request);

    void notifySftpFailure(SftpFailureRequest request);

    void notifyChecker(CheckerRequest request);

    void notifyMaker(MakerRequest request);


    void notifyReconciliation(ReconciliationRequest request);

    void notifyDataRetrieval(DataRetrievalRequest request);
    public    void dispatch(BaseNotificationRequest request, NotificationType type,
                            NotificationChannel channel,
                            String permissionName,
                            Long moduleId,
                            String entityId,
                            String initiatedBy,
                            Boolean policyDetermined,
                            Map<String, String> vars);
    public void dispatch(BaseNotificationRequest request, NotificationType type,
                         NotificationChannel channel,
                         String permissionName,
                         Long moduleId,
                         String entityId,
                         String initiatedBy,

                         Map<String, String> vars);
}