package co.ke.emtechhousee.emtr.Auth.Role;

import co.ke.emtechhousee.emtr.Auth.Role.entitiescount.request.CountRequest;
import co.ke.emtechhousee.emtr.Auth.enums.ApprovalStatus;
import lombok.NonNull;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.Set;

@Repository
public interface RoleConfigRepository extends JpaRepository<RoleConfig, Long> {
    Page<RoleConfig> findByStatus(@NonNull Integer status, Pageable pageable);

    @Query("""
SELECT r FROM RoleConfig r 
WHERE (:status IS NULL OR r.status = :status) 
  AND (:approvalStatus IS NULL OR r.approvalStatus = :approvalStatus)
  AND (:searchTerm IS NULL OR :searchTerm = '' OR
       LOWER(r.name) LIKE LOWER(CONCAT('%', :searchTerm, '%')) OR
       LOWER(r.roleDescription) LIKE LOWER(CONCAT('%', :searchTerm, '%'))) ORDER BY r.creationDate
""")
    Page<RoleConfig> searchRoleConfig(
            @Param("status") Integer status,
            @Param("approvalStatus") ApprovalStatus approvalStatus,
            @Param("searchTerm") String searchTerm,
            Pageable pageable
    );
    @Query(nativeQuery = true, value = "select * from role_config where name = :name limit 1")
    Optional<RoleConfig> findByName(@NonNull String name);

    Optional<RoleConfig> findById(@NonNull Long id);

    @Query("""
SELECT new co.ke.emtechhousee.emtr.Auth.Role.entitiescount.request.CountRequest(
    COUNT(r),
    SUM(CASE WHEN r.status = 1 THEN 1 ELSE 0 END),
    SUM(CASE WHEN r.status = 0 THEN 1 ELSE 0 END),
    CAST(0 AS long),
    SUM(CASE WHEN r.approvalStatus = co.ke.emtechhousee.emtr.Auth.enums.ApprovalStatus.APPROVED THEN 1 ELSE 0 END),
    SUM(CASE WHEN r.approvalStatus = co.ke.emtechhousee.emtr.Auth.enums.ApprovalStatus.REJECTED THEN 1 ELSE 0 END),
    SUM(CASE WHEN r.approvalStatus = co.ke.emtechhousee.emtr.Auth.enums.ApprovalStatus.PENDING_UPDATE_APPROVAL THEN 1 ELSE 0 END),
    SUM(CASE WHEN r.approvalStatus = co.ke.emtechhousee.emtr.Auth.enums.ApprovalStatus.PENDING_ONBOARDING_APPROVAL THEN 1 ELSE 0 END)
)
FROM RoleConfig r
""")
    CountRequest getRoleCounts();






    @Query(nativeQuery = true, value = "select email from user_config uc join user_role_config urc on uc.id = urc.user join role_config rc on rc.id = urc.role where access_rights regexp 'REVIEW_ATM_RECON'")
    Set<String> getAllATMReviewer();

    @Query(nativeQuery = true, value = "select email from user_config uc join user_role_config urc on uc.id = urc.user join role_config rc on rc.id = urc.role where rc.name regexp 'ADMIN'")
    Set<String> getAllAdmins();
    interface Reviewer{
        String getEmail();
    }
}
