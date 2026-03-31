package co.ke.emtechhousee.emtr.Auth.policies.repositories;

import co.ke.emtechhousee.emtr.Auth.enums.ApprovalStatus;
import co.ke.emtechhousee.emtr.Auth.policies.entities.PoliciesConfig;
import co.ke.emtechhousee.emtr.Auth.policies.enums.PERMISSION_CATEGORY;
import co.ke.emtechhousee.emtr.Auth.policies.enums.PoliciesStatus;
import co.ke.emtechhousee.emtr.Auth.policies.records.responses.PoliciesCountResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface PoliciesRepository extends JpaRepository<PoliciesConfig, Long> {
    @Query(
            value = """
               SELECT DISTINCT p
               FROM PoliciesConfig p
               LEFT JOIN PolicyModule pm ON pm.policiesConfig = p
               LEFT JOIN PolicyPermission pp ON pp.policiesConfig = p
               LEFT JOIN PolicyRole pr ON pr.policiesConfig = p
               WHERE (:policyName IS NULL OR LOWER(p.policyName) LIKE LOWER(CONCAT('%', CAST(:policyName AS string), '%')))
               AND (:moduleId IS NULL OR pm.moduleType.id = :moduleId)
               AND (:permissionId IS NULL OR pp.permission.id = :permissionId)
               AND (:permissionCategory IS NULL OR pp.permission.permissionCategory = :permissionCategory)
               AND (:permissionSub IS NULL OR pp.permission.permissionSubCategory = CAST(:permissionSub AS string))
               AND (:roleId IS NULL OR pr.roleConfig.id = :roleId)
                           AND (:policyStatus IS NULL OR p.policiesStatus=:policyStatus) AND(
                                       :approvalStatus IS NULL OR p.approvalStatus=:approvalStatus
                                       )
            """,
            countQuery = """
               SELECT COUNT(DISTINCT p)
               FROM PoliciesConfig p
               LEFT JOIN PolicyModule pm ON pm.policiesConfig = p
               LEFT JOIN PolicyPermission pp ON pp.policiesConfig = p
               LEFT JOIN PolicyRole pr ON pr.policiesConfig = p
               WHERE (:policyName IS NULL OR LOWER(p.policyName) LIKE LOWER(CONCAT('%', CAST(:policyName AS string), '%')))
               AND (:moduleId IS NULL OR pm.moduleType.id = :moduleId)
               AND (:permissionId IS NULL OR pp.permission.id = :permissionId)
               AND (:permissionCategory IS NULL OR pp.permission.permissionCategory = :permissionCategory)
               AND (:permissionSub IS NULL OR pp.permission.permissionSubCategory = CAST(:permissionSub AS string))
               AND (:roleId IS NULL OR pr.roleConfig.id = :roleId)
                           AND (:policyStatus IS NULL OR p.policiesStatus=:policyStatus)AND(
                                       :approvalStatus IS NULL OR p.approvalStatus=:approvalStatus
                                       )
            """
    )
    Page<PoliciesConfig> searchPolicies(
            @Param("policyName") String policyName,
            @Param("moduleId") Long moduleId,
            @Param("permissionId") Long permissionId,
            @Param("roleId") Long roleId,
            @Param("permissionCategory") PERMISSION_CATEGORY permissionCategory,
            @Param("permissionSub") String permissionSub,
            @Param("policyStatus") PoliciesStatus policiesStatus,
            @Param("approvalStatus") ApprovalStatus approvalStatus,

            Pageable pageable
    );

    boolean existsByPolicyName(String policyName);

    Optional<PoliciesConfig> findByPolicyName(String policyName);

    @Query("""
            SELECT new co.ke.emtechhousee.emtr.Auth.policies.records.responses.PoliciesCountResponse(
                SUM(CASE WHEN p.policiesStatus = co.ke.emtechhousee.emtr.Auth.policies.enums.PoliciesStatus.ACTIVE THEN 1 ELSE 0 END),
                SUM(CASE WHEN p.policiesStatus = co.ke.emtechhousee.emtr.Auth.policies.enums.PoliciesStatus.INACTIVE THEN 1 ELSE 0 END),
                SUM(CASE WHEN p.policiesStatus = co.ke.emtechhousee.emtr.Auth.policies.enums.PoliciesStatus.DELETED THEN 1 ELSE 0 END)
            )
            FROM PoliciesConfig p
            """)
    PoliciesCountResponse getPoliciesStatusCount();
}
