package co.ke.emtechhousee.emtr.Auth.Data.User;

import co.ke.emtechhousee.emtr.Auth.Data.Role.RoleAccessRights;
import lombok.*;

import java.io.Serializable;
import java.util.List;

@ToString
@Getter @Setter
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class UserRoleData implements Serializable {
    @Builder.Default
    private String name = null;

    @Builder.Default
    private List<RoleAccessRights> accessRights = null;
}
