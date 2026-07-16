package co.ke.emtechhousee.emtr.notificationengine;

import co.ke.emtechhousee.emtr.notificationengine.requests.*;
import co.ke.emtechhousee.emtr.notificationengine.response.NotificationSearchResponseDto;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface NotificationService {
    public Page<NotificationSearchResponseDto> searchNotificationByUserId(String email, Pageable pageable);
    void notifyLoginOtp(LoginOtpRequest request);

    void notifyPassword(PasswordRequest request);

    void notifyPasswordReset(PasswordResetRequest request);

    void notifyPasswordForgotRequest(PasswordForgotRequest request);

    void notifySftpFailure(SftpFailureRequest request);

    void notifyChecker(CheckerRequest request);

    void notifyMaker(MakerRequest request);


    void notifyReconciliation(ReconciliationRequest request);

    void notifyDataRetrieval(DataRetrievalRequest request);

    NotificationSearchResponseDto getNotificationById(Long notificationId);
}