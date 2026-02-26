package co.ke.emtechhousee.emtr.Auth.policies.entities;

import co.ke.emtechhousee.emtr.Auth.policies.enums.PermissionCategory;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Permissions {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String permissionName;

    private String permissionDescription;

    @Enumerated(EnumType.STRING)
    private PermissionCategory permissionCategory;
    private String createdBy;
    private LocalDateTime createdAt;
    private String updatedBy;
    private LocalDateTime updatedAt;


}
