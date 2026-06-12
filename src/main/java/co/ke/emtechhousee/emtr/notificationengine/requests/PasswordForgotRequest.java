package co.ke.emtechhousee.emtr.notificationengine.requests;

import lombok.*;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
public class PasswordForgotRequest extends AuthNotificationRequest {
    private String otp;
    private String expiry;
}
