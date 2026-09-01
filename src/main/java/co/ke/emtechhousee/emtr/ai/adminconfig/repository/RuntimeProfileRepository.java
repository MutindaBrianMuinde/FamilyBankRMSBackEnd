package co.ke.emtechhousee.emtr.ai.adminconfig.repository;

import co.ke.emtechhousee.emtr.ai.adminconfig.entity.RuntimeProfile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface RuntimeProfileRepository extends JpaRepository<RuntimeProfile, UUID> {

    Optional<RuntimeProfile> findFirstByCurrentTrueOrderByVersionDesc();

    long countByCurrentTrue();
}
