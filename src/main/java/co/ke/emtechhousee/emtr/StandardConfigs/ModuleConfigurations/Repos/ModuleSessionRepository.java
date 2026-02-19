package co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos;

import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleSession;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface ModuleSessionRepository extends JpaRepository<ModuleSession, Long> {
}
