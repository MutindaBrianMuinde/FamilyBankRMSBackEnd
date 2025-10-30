package co.ke.emtechhousee.emtr.Auth.Data.Http.Request.User;


import lombok.*;

import java.io.Serializable;

@ToString
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class UpdateUserRoleRequest implements Serializable {
    private Long roleId;
    private  String email;
}
