package co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos;

import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ModuleTypeRepo extends JpaRepository<ModuleType, Long> {
}
