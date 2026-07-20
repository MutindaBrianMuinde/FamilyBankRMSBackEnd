package co.ke.emtechhousee.emtr.notificationengine.requests;

import co.ke.emtechhousee.emtr.notificationengine.enums.EntityType;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
public abstract class BusinessNotificationRequest extends BaseNotificationRequest {
    private Long moduleId;
    private String entityId;
    private String initiatedBy;
    private EntityType entityType;
    private String entityName;
    private String outcome;  // approval result e.g. APPROVED / REJECTED
}