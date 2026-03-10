package co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.Repositories;
import co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.Models.GlobalRollbackRequest;
import co.ke.emtechhousee.emtr.StandardConfigs.RollbackConfigs.Models.RequestStatus;
import org.springframework.data.jpa.domain.Specification;

import jakarta.persistence.criteria.Predicate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public class GlobalRollbackRequestSpecification {

    public static Specification<GlobalRollbackRequest> filter(
            RequestStatus requestStatus,
            LocalDateTime dateFrom,
            LocalDateTime dateTo,
            LocalDateTime reconDateFrom,
            LocalDateTime reconDateTo,
            String requestedBy,
            String verifiedBy,
            LocalDateTime verifiedFrom,
            LocalDateTime verifiedTo
    ) {

        return (root, query, cb) -> {

            List<Predicate> predicates = new ArrayList<>();

            if (requestStatus != null) {
                predicates.add(
                        cb.equal(root.get("requestStatus"), requestStatus)
                );
            }

            if (dateFrom != null) {
                predicates.add(
                        cb.greaterThanOrEqualTo(root.get("createdAt"), dateFrom)
                );
            }

            if (dateTo != null) {
                predicates.add(
                        cb.lessThanOrEqualTo(root.get("createdAt"), dateTo)
                );
            }

            if (reconDateFrom != null) {
                predicates.add(
                        cb.greaterThanOrEqualTo(root.get("reconDate"), reconDateFrom)
                );
            }

            if (reconDateTo != null) {
                predicates.add(
                        cb.lessThanOrEqualTo(root.get("reconDate"), reconDateTo)
                );
            }

            if (requestedBy != null) {
                predicates.add(
                        cb.equal(root.get("requestedBy"), requestedBy)
                );
            }

            if (verifiedBy != null) {
                predicates.add(
                        cb.equal(root.get("verifiedBy"), verifiedBy)
                );
            }

            if (verifiedFrom != null) {
                predicates.add(
                        cb.greaterThanOrEqualTo(root.get("verifiedAt"), verifiedFrom)
                );
            }

            if (verifiedTo != null) {
                predicates.add(
                        cb.lessThanOrEqualTo(root.get("verifiedAt"), verifiedTo)
                );
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }
}