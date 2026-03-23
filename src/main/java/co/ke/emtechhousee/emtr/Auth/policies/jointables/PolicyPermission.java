package co.ke.emtechhousee.emtr.Auth.policies.jointables;

import co.ke.emtechhousee.emtr.Auth.policies.entities.Permissions;
import co.ke.emtechhousee.emtr.Auth.policies.entities.PoliciesConfig;
import jakarta.persistence.*;
import lombok.*;

@Entity
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Getter
@Setter
public class PolicyPermission {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    private PoliciesConfig policiesConfig;

    @ManyToOne
    private Permissions permission;
}
