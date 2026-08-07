package co.ke.emtechhousee.emtr.Auth.User.Response;

import lombok.*;

@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class AuthResponse {
    String accessToken;
    String refreshToken;
    String iat;
    String expAt;
}
