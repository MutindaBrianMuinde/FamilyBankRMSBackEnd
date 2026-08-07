package co.ke.emtechhousee.emtr.Auth.User.Request;

import jakarta.persistence.Embeddable;

@Embeddable
public record DeviceIdList(
        String deviceId,
        String ipAddress,
        String deviceType
) {
}
