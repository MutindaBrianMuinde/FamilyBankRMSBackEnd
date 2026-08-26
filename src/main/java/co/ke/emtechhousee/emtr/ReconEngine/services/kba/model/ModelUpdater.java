package co.ke.emtechhousee.emtr.ReconEngine.services.kba.model;

import co.ke.emtechhousee.emtr.ReconEngine.repositories.PreprocessingConfigurationsRepository;
import co.ke.emtechhousee.emtr.ReconEngine.services.kba.events.MatchEvent;
import co.ke.emtechhousee.emtr.ReconEngine.services.kba.config.PredictiveProperties;
import co.ke.emtechhousee.emtr.ReconEngine.services.kba.features.FeatureVectorizer;
import co.ke.emtechhousee.emtr.ReconEngine.services.kba.features.MatchFeatureExtractor;
import co.ke.emtechhousee.emtr.ReconEngine.services.kba.features.MatchFeatures;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import weka.classifiers.Classifier;
import weka.classifiers.UpdateableClassifier;
import weka.core.Instance;
import weka.core.Instances;
import weka.core.SerializationHelper;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
@Service
@RequiredArgsConstructor
public class ModelUpdater {

    private final ModelRegistry registry;
    private final PredictiveProperties properties;
    private final ClassifierFactory classifierFactory;
    private final MatchFeatureExtractor extractor;
    private final PreprocessingConfigurationsRepository preprocessingConfigurationsRepository;

    private final Map<Long, List<MatchEvent>> eventBuffer = new ConcurrentHashMap<>();

    private final Map<Long, List<MatchFeatures>> cumulativeFeatureBuffer = new ConcurrentHashMap<>();

    @EventListener
    public void onMatchConfirmed(MatchEvent event) {
        Long moduleTypeId = event.getModuleTypeId();

        if (!properties.getContinuousLearning().isEnabled()) return;
        if (!isPredictiveMatchingEngaged(moduleTypeId)) return;

        List<MatchEvent> buffer = eventBuffer.computeIfAbsent(moduleTypeId, k -> new ArrayList<>());
        int size;
        synchronized (buffer) {
            buffer.add(event);
            size = buffer.size();
        }

        if (size >= properties.getContinuousLearning().getMinNewMatchesBeforeUpdate()) {
            flush(moduleTypeId);
        }
    }

    private boolean isPredictiveMatchingEngaged(Long moduleTypeId) {
        return preprocessingConfigurationsRepository
                .existsByModuleType_IdAndActiveTrueAndEngagePredictiveMatchingTrue(moduleTypeId);
    }

    private void flush(Long moduleTypeId) {
        List<MatchEvent> batch;
        List<MatchEvent> buffer = eventBuffer.get(moduleTypeId);
        if (buffer == null) return;

        synchronized (buffer) {
            if (buffer.isEmpty()) return;
            batch = new ArrayList<>(buffer);
            buffer.clear();
        }

        List<MatchFeatures> newExamples = extractBatchFeatures(batch);

        var loadedOpt = registry.getModel(moduleTypeId);

        if (loadedOpt.isEmpty()) {
            coldStart(moduleTypeId, newExamples);
        } else {
            updateExisting(moduleTypeId, loadedOpt.get(), newExamples);
        }
    }

    private List<MatchFeatures> extractBatchFeatures(List<MatchEvent> batch) {
        List<MatchFeatures> examples = new ArrayList<>(batch.size() * 2);

        for (MatchEvent e : batch) {
            MatchFeatures f = extractor.extract(e.getCore(), e.getThirdParty());
            f.isKnownMatch = true;
            examples.add(f);
        }

        for (int i = 0; i < batch.size(); i++) {
            int j = (i + 1) % batch.size();
            if (i == j) continue;
            MatchFeatures f = extractor.extract(batch.get(i).getCore(), batch.get(j).getThirdParty());
            f.isKnownMatch = false;
            examples.add(f);
        }
        return examples;
    }

    private void coldStart(Long moduleTypeId, List<MatchFeatures> firstBatch) {
        try {
            Instances header = FeatureVectorizer.buildHeader();
            Instances dataset = new Instances(header, firstBatch.size());
            for (MatchFeatures f : firstBatch) {
                dataset.add(FeatureVectorizer.toLabeledInstance(f, header));
            }

            Classifier classifier = classifierFactory.create();
            classifier.buildClassifier(dataset);

            persist(moduleTypeId, classifier, header);
            registry.loadModel(moduleTypeId);

            if (!classifierFactory.isConfiguredForIncrementalUpdates()) {
                appendToCumulativeBuffer(moduleTypeId, firstBatch);
            }

            log.info("Self-trained a NEW predictive-matching model for moduleTypeId={} from its first {} " +
                            "confirmed matches ({} training examples with in-batch negatives) — cold start complete.",
                    moduleTypeId, firstBatch.size() / 2, firstBatch.size());
        } catch (Exception e) {
            log.error("Cold-start training failed for moduleTypeId={} — will retry on the next batch of " +
                    "confirmed matches.", moduleTypeId, e);
        }
    }

    private void updateExisting(Long moduleTypeId, ModelRegistry.LoadedModel loaded,
                                List<MatchFeatures> newExamples) {
        Classifier classifier = loaded.classifier();
        Instances header = loaded.header();

        try {
            if (classifier instanceof UpdateableClassifier updateable) {
                for (MatchFeatures f : newExamples) {
                    Instance instance = FeatureVectorizer.toLabeledInstance(f, header);
                    updateable.updateClassifier(instance);
                }
                persist(moduleTypeId, classifier, header);
                log.info("Incrementally updated predictive-matching model for moduleTypeId={} with {} " +
                        "instances (true streaming update, no rebuild).", moduleTypeId, newExamples.size());

            } else {
                List<MatchFeatures> cumulative = appendToCumulativeBuffer(moduleTypeId, newExamples);

                Instances dataset = new Instances(header, cumulative.size());
                for (MatchFeatures f : cumulative) {
                    dataset.add(FeatureVectorizer.toLabeledInstance(f, header));
                }

                Classifier rebuilt = classifierFactory.create();
                rebuilt.buildClassifier(dataset);

                persist(moduleTypeId, rebuilt, header);
                registry.loadModel(moduleTypeId);

                log.info("Rebuilt predictive-matching model for moduleTypeId={} ({} classifier is not " +
                                "incrementally updateable) over a rolling window of {} examples.",
                        moduleTypeId, classifier.getClass().getSimpleName(), cumulative.size());
            }
        } catch (Exception e) {
            log.error("Incremental update failed for moduleTypeId={} — model on disk left untouched.",
                    moduleTypeId, e);
        }
    }

    private List<MatchFeatures> appendToCumulativeBuffer(Long moduleTypeId, List<MatchFeatures> newExamples) {
        List<MatchFeatures> cumulative = cumulativeFeatureBuffer.computeIfAbsent(moduleTypeId, k -> new ArrayList<>());
        synchronized (cumulative) {
            cumulative.addAll(newExamples);
            int cap = properties.getContinuousLearning().getMaxCumulativeExamplesForFullRebuild();
            if (cumulative.size() > cap) {
                cumulative.subList(0, cumulative.size() - cap).clear();
            }
            return new ArrayList<>(cumulative);
        }
    }

    private void persist(Long moduleTypeId, Classifier classifier, Instances header) throws Exception {
        Path path = registry.resolveModelPath(moduleTypeId);
        SerializationHelper.writeAll(path.toString(), new Object[]{classifier, header});
    }
}