package co.ke.emtechhousee.emtr.Auth.Data.Http.Request.Role;

import co.ke.emtechhousee.emtr.Auth.Role.AccessRight;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.*;

import java.io.Serializable;
import java.util.List;

@ToString
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class UpdateRoleConfigRequest implements Serializable {
    private Long id;

    @JsonProperty(value = "name")
    private String name;

    @JsonProperty(value = "privileges")
    private List<AccessRight> accessRights;
}
