package co.ke.emtechhousee.emtr.ReconEngine.services.kba.model;

import co.ke.emtechhousee.emtr.ReconEngine.services.kba.config.PredictiveProperties;
import co.ke.emtechhousee.emtr.ReconEngine.services.kba.features.FeatureVectorizer;
import co.ke.emtechhousee.emtr.ReconEngine.services.kba.features.MatchFeatures;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import weka.classifiers.Classifier;
import weka.classifiers.Evaluation;
import weka.core.Instances;
import weka.core.SerializationHelper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;


@Slf4j
@Service
public class ModelTrainer {

    private final ClassifierFactory classifierFactory;
    private final PredictiveProperties properties;

    public ModelTrainer(ClassifierFactory classifierFactory, PredictiveProperties properties) {
        this.classifierFactory = classifierFactory;
        this.properties = properties;
    }


    public static class TrainingResult {
        public final Classifier classifier;
        public final Instances header;
        public final Evaluation evaluation;
        public final int positiveCount;
        public final int negativeCount;

        TrainingResult(Classifier classifier, Instances header, Evaluation evaluation,
                       int positiveCount, int negativeCount) {
            this.classifier = classifier;
            this.header = header;
            this.evaluation = evaluation;
            this.positiveCount = positiveCount;
            this.negativeCount = negativeCount;
        }

        public String summary() throws Exception {
            return String.format(
                    "positives=%d negatives=%d | 10-fold CV accuracy=%.2f%% | weighted F1=%.3f | ROC AUC=%.3f%n%s",
                    positiveCount, negativeCount,
                    evaluation.pctCorrect(),
                    evaluation.weightedFMeasure(),
                    evaluation.weightedAreaUnderROC(),
                    evaluation.toMatrixString("Confusion matrix (rows = actual, cols = predicted)"));
        }
    }

    public TrainingResult trainAndSave(List<MatchFeatures> examples, Path outputPath) throws Exception {
        if (examples.isEmpty()) {
            throw new IllegalArgumentException("No training examples supplied — cannot train an empty model.");
        }

        long positives = examples.stream().filter(f -> f.isKnownMatch).count();
        long negatives = examples.size() - positives;
        if (positives == 0 || negatives == 0) {
            throw new IllegalArgumentException(
                    "Training set must contain both classes — got positives=" + positives + " negatives=" + negatives);
        }

        Instances header = FeatureVectorizer.buildHeader();
        Instances dataset = new Instances(header, examples.size());
        for (MatchFeatures f : examples) {
            dataset.add(FeatureVectorizer.toLabeledInstance(f, header));
        }

        Classifier classifier = classifierFactory.create();
        classifier.buildClassifier(dataset);

        Evaluation evaluation = new Evaluation(dataset);
        evaluation.crossValidateModel(classifierFactory.create(), dataset, 10, new Random(properties.getRandomSeed()));

        Files.createDirectories(outputPath.getParent());
        SerializationHelper.writeAll(outputPath.toString(), new Object[]{classifier, header});


        return new TrainingResult(classifier, header, evaluation, (int) positives, (int) negatives);
    }
}