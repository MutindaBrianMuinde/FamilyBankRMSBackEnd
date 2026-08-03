package co.ke.emtechhousee.emtr.Auth.Data.Http.Request.User;

import lombok.*;

import java.io.Serializable;

@ToString
@Getter @Setter
@AllArgsConstructor
@NoArgsConstructor
public class ForgotPasswordRequest implements Serializable {
    private String email;
}
