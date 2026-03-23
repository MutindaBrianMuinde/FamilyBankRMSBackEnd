package co.ke.emtechhousee.emtr.Auth.policies.repositories;

import co.ke.emtechhousee.emtr.Auth.policies.entities.Permissions;
import co.ke.emtechhousee.emtr.Auth.policies.enums.PERMISSION_CATEGORY;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;

import java.util.ArrayList;
import java.util.List;
public class PermissionSpecificationQueries {
    public static Specification<Permissions> search(String permissionName, PERMISSION_CATEGORY permissionCategory) {
        return (root, query, criteriaBuilder) -> {
            List<Predicate> predicates = new ArrayList<>();

            if (permissionName != null && !permissionName.isBlank()) {
                predicates.add(criteriaBuilder.like(
                        criteriaBuilder.lower(root.get("permissionName")),
                        "%" + permissionName.toLowerCase() + "%"
                ));
            }

            if (permissionCategory != null) {
                predicates.add(criteriaBuilder.equal(
                        root.get("permissionCategory"),
                        permissionCategory
                ));
            }

            // Sort by permissionCategory first, then by permissionSubCategory
            query.orderBy(
                    criteriaBuilder.asc(root.get("permissionCategory")),
                    criteriaBuilder.asc(root.get("permissionSubCategory"))
            );

            return criteriaBuilder.and(predicates.toArray(new Predicate[0]));
        };
    }
}