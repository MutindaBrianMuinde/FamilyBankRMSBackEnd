package co.ke.emtechhousee.emtr.notificationengine.requests;

import lombok.*;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
public class SftpFailureRequest extends BusinessNotificationRequest {
    private String resourceName;
    private String reason;
    private String time;
}
