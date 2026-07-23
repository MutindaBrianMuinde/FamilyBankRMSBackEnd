package co.ke.emtechhousee.emtr.Auth.User;


import co.ke.emtechhousee.emtr.Auth.Role.RoleConfig;
import co.ke.emtechhousee.emtr.Auth.User.Request.DeviceIdList;
import co.ke.emtechhousee.emtr.Auth.UserPasswords.UserPassword;
import co.ke.emtechhousee.emtr.Auth.enums.ApprovalStatus;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.UpdateTimestamp;
import org.springframework.security.core.context.SecurityContextHolder;

import java.io.Serializable;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

//@ToString
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
@EqualsAndHashCode(of = {"id"})
@DynamicUpdate
@Entity
@Table(name = "user_config", uniqueConstraints = {
        @UniqueConstraint(name = "user_email", columnNames = {"email"}),
})

public class User implements Serializable {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false, updatable = false)
    private Long id;

    @Column(name = "email")
    private String email;

    @Column(name = "first_name")
    private String firstName;

    @Column(name = "last_name")
    private String lastName;

    private String maker;
    @JsonIgnore
    @Column(name = "passwords")
    @OneToMany(cascade = CascadeType.ALL, fetch = FetchType.EAGER)
    private List<UserPassword> passwords;

    @Column(name = "status")
    private String status;

    @Column(name = "first_login")
    private Integer firstLogin;

    private Boolean hasAcceptedTerms = false;

    @ElementCollection
    private List<DeviceIdList> deviceId;

    @CreationTimestamp
    @JsonFormat(pattern = "dd-MMM-yyyy HH:mm:ss")
    @Column(name = "creation_date", nullable = false)
    private Timestamp creationDate;

    @UpdateTimestamp
    @JsonFormat(pattern = "dd-MMM-yyyy HH:mm:ss")
    @Column(name = "update_date", nullable = false)
    private Timestamp updateDate;

    @JsonFormat(pattern = "dd-MMM-yyyy HH:mm:ss")
    @Column(name = "delete_date")
    private Timestamp deletedDate;

    @Column(name = "login_status")
    private Integer isLoggedIn = 0;

    @JsonIgnore
    private Timestamp lastLogin = new Timestamp(System.currentTimeMillis());

    @Column(name = "reset_password_token")
    private String resetPasswordToken;

    @Column(name = "reset_password_token_expire")
    private Timestamp resetPasswordTokenExpire;

    @ElementCollection
    @CollectionTable(name = "user_recons_assigned", joinColumns = @JoinColumn(name = "user_id"))
    @Column(name = "recon_type")
    private Set<String> reconsAssigned;

    @ManyToOne
    private RoleConfig roleConfig;

    @Enumerated(EnumType.STRING)
    private ApprovalStatus approvalStatus;

    private String approvalRemarks;

    private LocalDateTime lastRefreshedAt;

    private LocalDateTime tokenRevokedAt;



    //    @ManyToMany(fetch = FetchType.LAZY, cascade = {CascadeType.PERSIST, CascadeType.MERGE, CascadeType.DETACH, CascadeType.REFRESH})
//    @JoinTable(
//            name = "ReconAssociated",
//            joinColumns = @JoinColumn(name = "user_email", referencedColumnName = "email"),
//            inverseJoinColumns = @JoinColumn(name = "recon_type", referencedColumnName = "reconType")
//)
//    @JsonIgnore
//    private Set<ReconTypeEntity> assignedRecons = new HashSet<>();
    @PrePersist
    public void prePersist() {
        maker = getCurrentUser();
//        approvalStatus = ApprovalStatus.PENDING_ONBOARDING_APPROVAL;
//        status = "Inactive";
    }
    private String getCurrentUser() {
        return SecurityContextHolder.getContext().getAuthentication()==null?"SYSTEM":SecurityContextHolder.getContext().getAuthentication().getName();
    }
}
