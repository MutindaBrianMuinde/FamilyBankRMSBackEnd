package co.ke.emtechhousee.emtr.Auth.Data.Http.Request.Role;

import co.ke.emtechhousee.emtr.Auth.Role.AccessRight;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.*;

import java.io.Serializable;
import java.util.List;
import java.util.Set;

@ToString
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class CreateRoleConfigRequest implements Serializable {

    @NotNull(message = "Role name cannot be null")
    @NotEmpty(message = "Role name cannot be empty")
    private String roleName;

    private String  roleDescription;

    @NotNull(message = "configPolicy Id cannot be null")
    @NotEmpty(message = "Policy Id cannot be empty")
    private Set<Long> policyIds;

}
