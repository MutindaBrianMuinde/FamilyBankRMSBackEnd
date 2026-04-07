package co.ke.emtechhousee.emtr.Auth.policies.entities;

import co.ke.emtechhousee.emtr.Auth.enums.ApprovalStatus;
import co.ke.emtechhousee.emtr.Auth.policies.enums.PoliciesStatus;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PoliciesConfig {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String policyName;

    private String policyDescription;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;

    private LocalDateTime deletedAt;

    @Enumerated(EnumType.STRING)
    private PoliciesStatus policiesStatus;

    private Integer numberOfPermissions;

    private ApprovalStatus approvalStatus;

    private Boolean status;

    @PrePersist
    public void prePersist() {
        this.createdAt = LocalDateTime.now();
        policiesStatus=PoliciesStatus.INACTIVE;
    }


}
