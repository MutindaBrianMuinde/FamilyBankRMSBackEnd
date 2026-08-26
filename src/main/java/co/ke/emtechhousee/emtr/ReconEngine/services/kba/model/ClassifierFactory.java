package co.ke.emtechhousee.emtr.ReconEngine.services.kba.model;

import co.ke.emtechhousee.emtr.ReconEngine.services.kba.config.PredictiveProperties;
import org.springframework.stereotype.Component;
import weka.classifiers.Classifier;
import weka.classifiers.functions.Logistic;
import weka.classifiers.functions.SGD;
import weka.classifiers.trees.RandomForest;
import weka.core.SelectedTag;

@Component
public class ClassifierFactory {

    private final PredictiveProperties properties;

    public ClassifierFactory(PredictiveProperties properties) {
        this.properties = properties;
    }

    public Classifier create() {
        PredictiveProperties.Classifier config = properties.getClassifier();

        return switch (config.getAlgorithm()) {
            case LOGISTIC -> new Logistic();

            case RANDOM_FOREST -> {
                RandomForest rf = new RandomForest();
                rf.setNumIterations(config.getRandomForestNumTrees());
                rf.setMaxDepth(config.getRandomForestMaxDepth());
                yield rf;
            }

            case SGD_LOG_LOSS -> {
                SGD sgd = new SGD();
                try {
                    sgd.setLossFunction(new SelectedTag(SGD.LOGLOSS, SGD.TAGS_SELECTION));
                    sgd.setLearningRate(config.getSgdLearningRate());
                } catch (Exception e) {
                    throw new IllegalStateException("Failed to configure SGD classifier", e);
                }
                yield sgd;
            }
        };
    }

    public boolean isConfiguredForIncrementalUpdates() {
        return properties.getClassifier().getAlgorithm() == PredictiveProperties.ClassifierAlgorithm.SGD_LOG_LOSS;
    }
}