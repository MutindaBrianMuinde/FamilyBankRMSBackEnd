package co.ke.emtechhousee.emtr.Auth.policies;

import co.ke.emtechhousee.emtr.Auth.policies.entities.PoliciesRoles;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface PoliciesRolesRepository extends JpaRepository<PoliciesRoles, Long> {
    @Query("""
            SELECT pr FROM PoliciesRoles pr
            WHERE (:policyName IS NULL OR pr.policy.policyName=:policyName)AND
            (:moduleId IS NULL OR pr.moduleType.id =:moduleId) AND 
            (:permissionId IS NULL OR pr.permissions.id=:permissionId)AND
            (:permissionCategory IS NULL OR pr.permissions.permissionCategory=:permissionCategory)
            """)
    Page<PoliciesRoles> searchPoliciesRoles(
            @Param("policyName") String  policyName,
            @Param("moduleId") Long moduleId,
            @Param("permissionId") Long permissionId,
            @Param("permissionCategory") String permissionCategory,
            Pageable pageable
    );
    @Query("""
    SELECT DISTINCT pr.policy.id FROM PoliciesRoles pr
    WHERE (:policyName IS NULL OR pr.policy.policyName = :policyName)
    AND (:moduleId IS NULL OR pr.moduleType.id = :moduleId)
    AND (:permissionId IS NULL OR pr.permissions.id = :permissionId)
    AND (:permissionCategory IS NULL OR pr.permissions.permissionCategory = :permissionCategory)
""")
    Page<Long> searchPolicyIds(
            @Param("policyName") String policyName,
            @Param("moduleId") Long moduleId,
            @Param("permissionId") Long permissionId,
            @Param("permissionCategory") String permissionCategory,
            Pageable pageable
    );



    List<PoliciesRoles> findByPolicyId(Long policyId);
    List<PoliciesRoles> findByPolicyIdIn(List<Long> policyIds);

}
