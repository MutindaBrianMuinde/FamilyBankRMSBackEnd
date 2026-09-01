package co.ke.emtechhousee.emtr.ai.adminconfig.repository;

import co.ke.emtechhousee.emtr.ai.adminconfig.entity.AiModelConfig;
import co.ke.emtechhousee.emtr.ai.adminconfig.entity.ModelType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface AiModelConfigRepository extends JpaRepository<AiModelConfig, UUID> {

    List<AiModelConfig> findAllByOrderByModelTypeAscCreatedAtDesc();

    List<AiModelConfig> findByModelType(ModelType modelType);
}
