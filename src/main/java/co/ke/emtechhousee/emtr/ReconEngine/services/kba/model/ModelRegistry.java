package co.ke.emtechhousee.emtr.ReconEngine.services.kba.model;

import co.ke.emtechhousee.emtr.ReconEngine.repositories.PreprocessingConfigurationsRepository;
import co.ke.emtechhousee.emtr.ReconEngine.services.kba.config.PredictiveProperties;
import co.ke.emtechhousee.emtr.ReconEngine.services.kba.features.FeatureVectorizer;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import weka.classifiers.Classifier;
import weka.core.Instances;
import weka.core.SerializationHelper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;


@Service
@Slf4j
@RequiredArgsConstructor
public class ModelRegistry {

    private final ModuleTypeRepo moduleTypeRepo;
    private final PreprocessingConfigurationsRepository preprocessingConfigurationsRepository;
    private final PredictiveProperties properties;

    private final Map<Long, LoadedModel> modelsByModuleType = new ConcurrentHashMap<>();

    public record LoadedModel(Classifier classifier, Instances header) {
    }

    @PostConstruct
    public void loadAllModels() {
        List<ModuleType> moduleTypes = moduleTypeRepo.findAll();
        int engagedCount = 0;

        for (ModuleType moduleType : moduleTypes) {
            boolean engaged = preprocessingConfigurationsRepository
                    .existsByModuleType_IdAndActiveTrueAndEngagePredictiveMatchingTrue(moduleType.getId());
            if (!engaged) {
                continue;
            }
            engagedCount++;
            loadModel(moduleType.getId());
        }

        log.info("PredictiveModelRegistry: predictive matching engaged for {} of {} module types; " +
                        "{} of those have a trained model currently loaded (the rest will run without ML " +
                        "predictions until trained).",
                engagedCount, moduleTypes.size(), modelsByModuleType.size());
    }


    public void loadModel(Long moduleTypeId) {
        Path path = resolveModelPath(moduleTypeId);

        if (!Files.exists(path)) {
            log.warn("No trained predictive-matching model found for moduleTypeId={} at {} — " +
                            "predictive matching will be skipped for this module until a model is trained there.",
                    moduleTypeId, path);
            modelsByModuleType.remove(moduleTypeId);
            return;
        }

        try {
            Object[] loaded = SerializationHelper.readAll(path.toString());
            Classifier classifier = (Classifier) loaded[0];

            Instances header;
            if (loaded.length >= 2 && loaded[1] instanceof Instances) {
                header = (Instances) loaded[1];
                log.info("Loaded predictive-matching model for moduleTypeId={} from {} (with bundled header)",
                        moduleTypeId, path);
            } else {
                header = FeatureVectorizer.buildHeader();
                log.info("Loaded predictive-matching model for moduleTypeId={} from {} (classifier only — " +
                        "reconstructed the feature schema locally since no header was bundled; this is expected " +
                        "for models trained via the Weka GUI and saved directly).", moduleTypeId, path);
            }

            modelsByModuleType.put(moduleTypeId, new LoadedModel(classifier, header));
        } catch (Exception e) {
            log.error("Failed to load predictive-matching model for moduleTypeId={} from {} — " +
                            "predictive matching will be skipped for this module until this is fixed.",
                    moduleTypeId, path, e);
            modelsByModuleType.remove(moduleTypeId);
        }
    }

    public void unloadModel(Long moduleTypeId) {
        modelsByModuleType.remove(moduleTypeId);
    }

    public Optional<LoadedModel> getModel(Long moduleTypeId) {
        return Optional.ofNullable(modelsByModuleType.get(moduleTypeId));
    }

    public Path resolveModelPath(Long moduleTypeId) {
        return Paths.get(properties.getModelDir(), "moduletype-" + moduleTypeId + ".model");
    }
}