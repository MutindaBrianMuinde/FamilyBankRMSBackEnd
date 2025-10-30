package co.ke.emtechhousee.emtr.Auth.Data.Http.Request.User;

import lombok.*;

import java.io.Serializable;

@ToString
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class ResetPasswordRequest implements Serializable {
    private String resetPasswordToken;
    private String password;
}
