package co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos;

import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ModuleTypeRepo extends JpaRepository<ModuleType, Long> {
        Optional<ModuleType> findByModuleName(String moduleName);
}
