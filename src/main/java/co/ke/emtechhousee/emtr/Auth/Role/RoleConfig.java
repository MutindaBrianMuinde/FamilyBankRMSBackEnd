package co.ke.emtechhousee.emtr.Auth.Role;

import co.ke.emtechhousee.emtr.Auth.enums.ApprovalStatus;
import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import lombok.extern.slf4j.Slf4j;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.UpdateTimestamp;

import jakarta.persistence.*;
import org.springframework.security.core.context.SecurityContextHolder;

import java.io.Serializable;
import java.sql.Timestamp;

@ToString
@Getter
@Setter
@EqualsAndHashCode(of = {"id"})
@DynamicUpdate
@Entity
@Slf4j
@Table(name = "role_config", uniqueConstraints = {
        @UniqueConstraint(name = "role_id", columnNames = {"id"})
})
public class RoleConfig implements Serializable {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", updatable = false, nullable = false)
    private Long id;

    @Column(name = "name")
    private String name;

    private String roleDescription;

    @Column(name = "status")
    private Integer status;

    private ApprovalStatus approvalStatus;

    @UpdateTimestamp
    @JsonFormat(pattern = "dd-MMM-yyyy HH:mm:ss")
    @Column(name = "create_date", nullable = false)
    private Timestamp creationDate;

    @UpdateTimestamp
    @JsonFormat(pattern = "dd-MMM-yyyy HH:mm:ss")
    @Column(name = "update_date", nullable = false)
    private Timestamp updateDate;

    private String maker;

    @PostLoad
    void fillTransient() {
//        log.info("Access rights are: {}", accessRights);
    }

    @PrePersist
    private void prePersist() {
//        status=0;
//        approvalStatus=ApprovalStatus.PENDING_ONBOARDING_APPROVAL;
        maker=getCurrentUser();
    }
    private String getCurrentUser() {
        return SecurityContextHolder.getContext().getAuthentication()==null?"SYSTEM":SecurityContextHolder.getContext().getAuthentication().getName();
    }
}
