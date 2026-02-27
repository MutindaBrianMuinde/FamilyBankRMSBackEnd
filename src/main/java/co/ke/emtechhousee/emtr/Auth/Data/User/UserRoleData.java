package co.ke.emtechhousee.emtr.Auth.Data.User;

import co.ke.emtechhousee.emtr.Auth.Data.Role.RoleAccessRights;
import co.ke.emtechhousee.emtr.Auth.policies.records.requests.PolicyConfiGRequestDTO;
import lombok.*;

import java.io.Serializable;
import java.util.List;

@ToString
@Getter @Setter
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class UserRoleData implements Serializable {
    private Long id;
    @Builder.Default
    private String name = null;

    @Builder.Default
    private List<PolicyConfiGRequestDTO> policyConfiGRequestDTOS = null;
}
