package co.ke.emtechhousee.emtr.notificationengine.requests;

import lombok.*;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
public class MakerRequest extends BusinessNotificationRequest {
    private String makerName;
    private String checkerName;
    private String status;
    private String actionType;
    private String entityName;
    private String remarks;
    private String reviewedAt;
}