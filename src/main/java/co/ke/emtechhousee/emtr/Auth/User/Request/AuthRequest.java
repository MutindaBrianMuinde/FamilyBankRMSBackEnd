package co.ke.emtechhousee.emtr.Auth.User.Request;

import co.ke.emtechhousee.emtr.Auth.Config.xssSanitizer.Sanitize;
import lombok.*;

@Data
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class AuthRequest {
    String accessToken;
    String refreshToken;
}
