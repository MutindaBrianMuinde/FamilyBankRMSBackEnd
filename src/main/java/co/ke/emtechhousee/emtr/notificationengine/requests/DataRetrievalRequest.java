package co.ke.emtechhousee.emtr.notificationengine.requests;

import lombok.*;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
public class DataRetrievalRequest extends BusinessNotificationRequest {
    private String resourceName;
    private String source;
    private String recordsRetrieved;
    private String fileReference;
    private String retrievedAt;
}