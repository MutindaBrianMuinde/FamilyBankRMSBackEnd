package co.ke.emtechhousee.emtr.notificationengine.requests;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
public abstract class AuthNotificationRequest extends BaseNotificationRequest {
    private String userId;
}