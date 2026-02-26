package co.ke.emtechhousee.emtr.Auth.policies.repositories;

import co.ke.emtechhousee.emtr.Auth.policies.entities.Permissions;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface PermissionsRepository extends JpaRepository<Permissions, Long> {
@Query("""
SELECT p FROM Permissions p
 WHERE (:permissionName IS NULL OR p.permissionName = :permissionName )AND
(:permissionCtegory IS NULL OR p.permissionCategory =:permissionCtegory)
""")
Page<Permissions> searchPermissions(
            @Param("permissionName") String permissionName,
            @Param("permissionCtegory") String permissionCategory,
            Pageable pageable
);
}
