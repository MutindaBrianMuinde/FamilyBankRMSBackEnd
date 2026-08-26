package co.ke.emtechhousee.emtr.ReconEngine.services.kba.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "emtr.ml.predictive-matching")
@Getter
@Setter
public class PredictiveProperties {

    private String modelDir = "/var/emtr/ml-models";

    private double autoMatchThreshold = 0.4;

    private double draftReviewThreshold = 0.25;

    private int negativesPerPositive = 3;

    private long randomSeed = 42L;

    private Classifier classifier = new Classifier();
    private Blocking blocking = new Blocking();
    private ContinuousLearning continuousLearning = new ContinuousLearning();

    @Getter
    @Setter
    public static class Classifier {
        private ClassifierAlgorithm algorithm = ClassifierAlgorithm.LOGISTIC;

        private int randomForestNumTrees = 100;

        private int randomForestMaxDepth = 0;

        private double sgdLearningRate = 0.01;
    }

    @Getter
    @Setter
    public static class Blocking {
        private double amountWindowPercent = 0.15;
        private int dateWindowDays = 45;
        private int maxCandidatesPerTransaction = 500;
    }

    @Getter
    @Setter
    public static class ContinuousLearning {
        private boolean enabled = true;


        private ContinuousLearningMode mode = ContinuousLearningMode.INCREMENTAL;


        private int minNewMatchesBeforeUpdate = 25;

        private int maxCumulativeExamplesForFullRebuild = 5000;

        // SCHEDULED_RETRAIN mode only. Standard Spring cron expression. Leave blank/unset to disable scheduled retraining even if mode includes SCHEDULED_RETRAIN.
        private String fullRetrainCron = "";

        //SCHEDULED_RETRAIN mode only: how many days of history to pull for a full rebuild.
        private int fullRetrainLookbackDays = 180;
    }

    public enum ClassifierAlgorithm {
        LOGISTIC, RANDOM_FOREST, SGD_LOG_LOSS
    }

    public enum ContinuousLearningMode {
        INCREMENTAL, SCHEDULED_RETRAIN, BOTH
    }
}