package co.ke.emtechhousee.emtr.notificationengine.requests;

import lombok.*;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
public class ReconciliationRequest extends BusinessNotificationRequest {
    private String resourceName;
    private String totalRecords;
    private String matched;
    private String unmatched;
    private String exceptions;
    private String completedAt;
}

