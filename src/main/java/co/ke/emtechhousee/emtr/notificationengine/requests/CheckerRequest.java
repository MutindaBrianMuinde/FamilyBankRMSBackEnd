package co.ke.emtechhousee.emtr.notificationengine.requests;

import lombok.*;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
public class CheckerRequest extends BusinessNotificationRequest {
    private String checkerName;
    private String makerName;
    private String actionType;
    private String entityName;
    private String description;
    private String submittedAt;
    private String appLink;
}