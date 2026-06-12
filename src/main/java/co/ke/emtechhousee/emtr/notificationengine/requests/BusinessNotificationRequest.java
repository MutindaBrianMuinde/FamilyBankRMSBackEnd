package co.ke.emtechhousee.emtr.notificationengine.requests;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
public abstract class BusinessNotificationRequest extends BaseNotificationRequest {
    private String policyId;
    private String entityId;
    private String initiatedBy;
}