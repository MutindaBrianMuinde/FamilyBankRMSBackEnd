package co.ke.emtechhousee.emtr.ReconEngine.services.kba.training;

import co.ke.emtechhousee.emtr.ReconEngine.services.kba.features.FeatureVectorizer;
import co.ke.emtechhousee.emtr.ReconEngine.services.kba.features.MatchFeatures;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import weka.core.Instances;
import weka.core.converters.ArffSaver;

import java.io.File;
import java.util.List;


@Slf4j
@Component
@RequiredArgsConstructor
public class ArffExporter {

    public void export(List<MatchFeatures> examples, File outputFile) throws Exception {
        Instances header = FeatureVectorizer.buildHeader();
        Instances dataset = new Instances(header, examples.size());

        for (MatchFeatures f : examples) {
            dataset.add(FeatureVectorizer.toLabeledInstance(f, header));
        }

        ArffSaver saver = new ArffSaver();
        saver.setInstances(dataset);
        saver.setFile(outputFile);
        saver.writeBatch();

        long positives = examples.stream().filter(f -> f.isKnownMatch).count();
        log.info("Exported {} examples ({} positive, {} negative) to {}", examples.size(), positives, examples.size() - positives, outputFile.getAbsolutePath());
    }
}