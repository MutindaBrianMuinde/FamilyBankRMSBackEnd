package co.ke.emtechhousee.emtr.Auth.policies.entities;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import lombok.*;

@Entity
@NoArgsConstructor
@AllArgsConstructor
@Getter
@Setter
@Builder
public class RBAConfig {
    @Id
    private Long id;

    private String name;

    private String moduleName;

}
