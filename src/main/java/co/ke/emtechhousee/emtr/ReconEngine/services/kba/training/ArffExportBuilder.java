package co.ke.emtechhousee.emtr.ReconEngine.services.kba.training;

import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.ReconEngine.services.kba.config.PredictiveProperties;
import co.ke.emtechhousee.emtr.ReconEngine.services.kba.features.MatchFeatureExtractor;
import co.ke.emtechhousee.emtr.ReconEngine.services.kba.features.MatchFeatures;
import co.ke.emtechhousee.emtr.ReconEngine.services.kba.features.TransactionAggregator;

import java.io.File;
import java.nio.file.Path;
import java.util.List;

public class ArffExportBuilder {

    public static void main(String[] args) throws Exception {
        if (args.length < 2) {
            System.err.println("Usage: ArffBootstrapExportRunner <csvPath> <outputArffPath>");
            System.exit(1);
        }

        Path csvPath = Path.of(args[0]);
        File outputArff = new File(args[1]);

        List<Transactions> transactions = new FileLoader().load(csvPath);

        PredictiveProperties properties = new PredictiveProperties();
        MatchFeatureExtractor extractor = new MatchFeatureExtractor();
        TransactionAggregator aggregator = new TransactionAggregator();
        PairingSampler sampler = new PairingSampler(extractor, properties, aggregator);

        List<MatchFeatures> trainingSet = sampler.buildTrainingSet(transactions, Transactions::getStatus);

        long positives = trainingSet.stream().filter(f -> f.isKnownMatch).count();

        if (trainingSet.isEmpty()) {
            System.err.println("No training examples were built — check STATUS values are populated.");
            System.exit(1);
        }

        new ArffExporter().export(trainingSet, outputArff);
        System.out.println();
    }
}