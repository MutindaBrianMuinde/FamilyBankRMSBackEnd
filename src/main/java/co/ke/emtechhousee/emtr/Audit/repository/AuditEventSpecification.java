package co.ke.emtechhousee.emtr.Audit.repository;

import co.ke.emtechhousee.emtr.Audit.dto.AuditEventFilterRequest;
import co.ke.emtechhousee.emtr.Audit.model.AuditEvent;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;

import java.util.ArrayList;
import java.util.List;

public class AuditEventSpecification {

    private AuditEventSpecification() {
    }

    public static Specification<AuditEvent> fromFilter(AuditEventFilterRequest f) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            // date range
            if (f.getFrom() != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("timestamp"), f.getFrom()));
            }
            if (f.getTo() != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("timestamp"), f.getTo()));
            }

            // enum filters
            if (f.getCategory() != null) {
                predicates.add(cb.equal(root.get("category"), f.getCategory()));
            }
            if (f.getSeverity() != null) {
                predicates.add(cb.equal(root.get("severity"), f.getSeverity()));
            }
            if (f.getStatus() != null) {
                predicates.add(cb.equal(root.get("status"), f.getStatus()));
            }

            // actor free-text (case-insensitive)
            if (f.getActor() != null && !f.getActor().isBlank()) {
                predicates.add(cb.like(
                        cb.lower(root.get("userEmail")),
                        "%" + f.getActor().toLowerCase() + "%"
                ));
            }

            // resource free-text — matches resource, resourceId or resourceName
            if (f.getResource() != null && !f.getResource().isBlank()) {
                String pattern = "%" + f.getResource().toLowerCase() + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("resource")), pattern),
                        cb.like(cb.lower(root.get("resourceId")), pattern),
                        cb.like(cb.lower(root.get("resourceName")), pattern)
                ));
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }
}
