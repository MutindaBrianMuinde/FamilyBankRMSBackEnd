package co.ke.emtechhousee.emtr.ai.adminconfig.repository;

import co.ke.emtechhousee.emtr.ai.adminconfig.entity.IndexProfile;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.IndexProfileStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface IndexProfileRepository extends JpaRepository<IndexProfile, UUID> {

    List<IndexProfile> findAllByOrderByCreatedAtDesc();

    Optional<IndexProfile> findFirstByStatus(IndexProfileStatus status);

    /** Retired profiles whose grace window has elapsed — candidates for permanent deletion. */
    List<IndexProfile> findByStatusAndRetiredAtBefore(IndexProfileStatus status, LocalDateTime cutoff);

    long count();
}
