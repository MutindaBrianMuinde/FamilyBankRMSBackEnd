package co.ke.emtechhousee.emtr.Auth.policies.entities;

import co.ke.emtechhousee.emtr.Auth.policies.enums.PERMISSION_CATEGORY;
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
    private PERMISSION_CATEGORY permissionCategory;
    private String permissionSubCategory;
//    private String createdBy;
//    private LocalDateTime createdAt;
//    private String updatedBy;
//    private LocalDateTime updatedAt;


}
