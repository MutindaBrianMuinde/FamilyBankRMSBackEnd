package co.ke.emtechhousee.emtr.Auth.policies.entities;

import co.ke.emtechhousee.emtr.Auth.Role.RoleConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import jakarta.persistence.*;
import lombok.*;

@Entity
@NoArgsConstructor
@AllArgsConstructor
@Getter
@Setter
@Builder
public class PoliciesRoles {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    private RoleConfig role;

    @ManyToOne
    private PoliciesConfig policy;

    @ManyToOne
    private ModuleType moduleType;

    @ManyToOne
    private Permissions permissions;
//    @ManyToOne
//    private RBAConfig rbacConfig;
}
