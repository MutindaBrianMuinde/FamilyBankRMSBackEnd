package co.ke.emtechhousee.emtr.ai.visualize.dashboard.repository;

import co.ke.emtechhousee.emtr.ai.visualize.dashboard.entity.SavedDashboard;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

/**
 * Persistence for user-saved AI dashboards. All reads are user-scoped so one user can never see or
 * mutate another's dashboards.
 */
public interface SavedDashboardRepository extends JpaRepository<SavedDashboard, UUID> {

    Page<SavedDashboard> findByUserIdOrderByUpdatedAtDesc(String userId, Pageable pageable);

    Optional<SavedDashboard> findByIdAndUserId(UUID id, String userId);
}
