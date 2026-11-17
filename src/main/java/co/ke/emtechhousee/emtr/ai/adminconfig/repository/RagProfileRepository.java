package co.ke.emtechhousee.emtr.ai.adminconfig.repository;

import co.ke.emtechhousee.emtr.ai.adminconfig.entity.RagProfile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RagProfileRepository extends JpaRepository<RagProfile, UUID> {

    List<RagProfile> findAllByOrderByCreatedAtDesc();

    Optional<RagProfile> findFirstByActiveTrue();

    long count();
}
