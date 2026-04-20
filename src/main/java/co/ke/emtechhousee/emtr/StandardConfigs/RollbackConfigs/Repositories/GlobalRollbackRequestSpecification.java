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
            String searchTerm,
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
            assert query != null;
            if (!Long.class.equals(query.getResultType())) {
                query.orderBy(
                        cb.desc(root.get("processedAt")),
                        cb.desc(root.get("createdAt")),
                        cb.desc(root.get("verifiedAt")),
                        cb.asc(root.get("id"))
                );
            }

            if (searchTerm != null && !searchTerm.isBlank()) {

                String likePattern = "%" + searchTerm.toLowerCase() + "%";

                List<Predicate> searchPredicates = new ArrayList<>();

                // requestedBy
                searchPredicates.add(
                        cb.like(cb.lower(root.get("requestedBy")), likePattern)
                );

//                // reason
//                searchPredicates.add(
//                        cb.like(cb.lower(root.get("reason")), likePattern)
//                );

                // reconDate (convert to string)
                searchPredicates.add(
                        cb.like(
                                cb.function("TO_CHAR", String.class,
                                        root.get("reconDate"),
                                        cb.literal("YYYY-MM-DD")),
                                likePattern
                        )
                );

                // lastRollBackDate (convert to string)
                searchPredicates.add(
                        cb.like(
                                cb.function("TO_CHAR", String.class,
                                        root.get("lastRollBackDate"),
                                        cb.literal("YYYY-MM-DD")),
                                likePattern
                        )
                );

                // Combine using OR
                predicates.add(
                        cb.or(searchPredicates.toArray(new Predicate[0]))
                );
            }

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