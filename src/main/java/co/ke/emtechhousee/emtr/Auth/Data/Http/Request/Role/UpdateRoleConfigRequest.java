package co.ke.emtechhousee.emtr.Auth.Data.Http.Request.Role;

import jakarta.validation.constraints.NotNull;
import lombok.*;

import java.io.Serializable;
import java.util.Set;

@ToString
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class UpdateRoleConfigRequest implements Serializable {
    private Long id;

    private String roleName;

    @NotNull(message = "policyIds cannot be null")
   private Set<Long> policyIds;

@NotNull(message = "Role description should not be null")
private String  roleDescription;
}
