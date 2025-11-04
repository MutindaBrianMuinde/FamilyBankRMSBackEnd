package co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos;

import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleConfig;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ModuleConfigRepo extends JpaRepository<ModuleConfig, Long> {
}
