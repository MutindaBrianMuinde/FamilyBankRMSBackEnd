package co.ke.emtechhousee.emtr.Auth.policies.entities;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PoliciesCount {
    @Id
    private Long id;

    private Integer activePoliciesCount;

    private Integer inactivePoliciesCount;

    private Integer deletedPoliciesCount;

    private LocalDateTime createdAt;
}
