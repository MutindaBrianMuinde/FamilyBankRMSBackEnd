package co.ke.emtechhousee.emtr.Auth.Data.Http.Request.User;

import lombok.*;

import java.io.Serializable;

@ToString
@Getter @Setter
@AllArgsConstructor
@NoArgsConstructor
public class UpdateUserRequest implements Serializable {
    private String firstName;
    private String lastName;
    private Long roleId;
    private String email;
}
