package co.ke.emtechhousee.emtr.ai.adminconfig.repository;

import co.ke.emtechhousee.emtr.ai.adminconfig.entity.ChunkingStrategy;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ChunkingStrategyRepository extends JpaRepository<ChunkingStrategy, UUID> {

    List<ChunkingStrategy> findAllByOrderByCreatedAtDesc();

    boolean existsByNameIgnoreCase(String name);

    long count();
}
