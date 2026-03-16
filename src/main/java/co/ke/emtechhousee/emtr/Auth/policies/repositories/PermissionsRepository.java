package co.ke.emtechhousee.emtr.Auth.policies.repositories;

import co.ke.emtechhousee.emtr.Auth.policies.entities.Permissions;
import co.ke.emtechhousee.emtr.Auth.policies.enums.PERMISSION_CATEGORY;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface PermissionsRepository extends JpaRepository<Permissions, Long>, JpaSpecificationExecutor<Permissions> {
    @Query("""
SELECT p FROM Permissions p
WHERE (:permissionName IS NULL OR LOWER(p.permissionName) LIKE LOWER(:permissionName))
AND (:permissionCategory IS NULL OR p.permissionCategory = :permissionCategory)
""")
    Page<Permissions> searchPermissions(
            @Param("permissionName") String permissionName,
            @Param("permissionCategory") PERMISSION_CATEGORY permissionCategory,
            Pageable pageable
    );

    List<Permissions> findByPermissionCategory(PERMISSION_CATEGORY permissionCategory);

}
