package co.ke.emtechhousee.emtr.Auth.policies.repositories;

import co.ke.emtechhousee.emtr.Auth.policies.entities.PoliciesConfig;
import co.ke.emtechhousee.emtr.Auth.policies.enums.PERMISSION_CATEGORY;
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
               WHERE (:policyName IS NULL OR p.policyName LIKE :policyName)
               AND (:moduleId IS NULL OR pm.moduleType.id = :moduleId OR pm.id IS NULL)
               AND (:permissionId IS NULL OR pp.permission.id = :permissionId OR pp.id IS NULL)
               AND (:permissionCategory IS NULL OR pp.permission.permissionCategory = :permissionCategory OR pp.id IS NULL)
               AND (:roleId IS NULL OR pr.roleConfig.id = :roleId OR pr.id IS NULL)
               AND(:permissionSub IS NULL OR pp.permission.permissionSubCategory=:permissionSub OR pp.id IS NULL )
        """,
            countQuery = """
               SELECT COUNT(DISTINCT p)
               FROM PoliciesConfig p
               LEFT JOIN PolicyModule pm ON pm.policiesConfig = p
               LEFT JOIN PolicyPermission pp ON pp.policiesConfig = p
               LEFT JOIN PolicyRole pr ON pr.policiesConfig = p
               WHERE (:policyName IS NULL OR p.policyName LIKE :policyName)
               AND (:moduleId IS NULL OR pm.moduleType.id = :moduleId OR pm.id IS NULL)
               AND (:permissionId IS NULL OR pp.permission.id = :permissionId OR pp.id IS NULL)
        """
    )
    Page<PoliciesConfig> searchPolicies(
            @Param("policyName") String policyName,
            @Param("moduleId") Long moduleId,
            @Param("permissionId") Long permissionId,
            @Param("roleId") Long  roleId,
            @Param("permissionCategory") PERMISSION_CATEGORY permissionCategory,
            @Param("permissionSub")  String permissionSub,
            Pageable pageable
    );

    boolean existsByPolicyName(String policyName);

   Optional< PoliciesConfig> findByPolicyName(String policyName);
}
