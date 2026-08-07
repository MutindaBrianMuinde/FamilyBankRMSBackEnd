package co.ke.emtechhousee.emtr.Auth.Data.Http.Request.User;

import lombok.*;

import java.io.Serializable;

@ToString
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class UpdateUserPasswordRequest implements Serializable {
    private String email;
    private String password;
}
