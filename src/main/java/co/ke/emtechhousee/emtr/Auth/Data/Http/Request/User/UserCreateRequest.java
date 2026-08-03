package co.ke.emtechhousee.emtr.Auth.Data.Http.Request.User;

import lombok.*;

import java.io.Serializable;

@ToString
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class UserCreateRequest implements Serializable {
    private String firstName;
    private String lastName;
    private String email;
    private Long role;
//    private String phoneNumber;
}
