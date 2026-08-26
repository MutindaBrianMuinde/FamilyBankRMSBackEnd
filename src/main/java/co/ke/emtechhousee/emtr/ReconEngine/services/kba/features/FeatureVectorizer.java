package co.ke.emtechhousee.emtr.ReconEngine.services.kba.features;

import weka.core.Attribute;
import weka.core.DenseInstance;
import weka.core.Instance;
import weka.core.Instances;

import java.util.ArrayList;


public final class FeatureVectorizer {

    public static final String CLASS_ATTRIBUTE_NAME = "class";
    public static final String CLASS_MATCH = "MATCH";
    public static final String CLASS_NO_MATCH = "NO_MATCH";

    private FeatureVectorizer() {
    }


    public static Instances buildHeader() {
        ArrayList<Attribute> attributes = new ArrayList<>();
        for (String name : MatchFeatures.ATTRIBUTE_NAMES) {
            attributes.add(new Attribute(name));
        }

        ArrayList<String> classValues = new ArrayList<>();
        classValues.add(CLASS_NO_MATCH);
        classValues.add(CLASS_MATCH);
        attributes.add(new Attribute(CLASS_ATTRIBUTE_NAME, classValues));

        Instances header = new Instances("PredictiveMatch", attributes, 0);
        header.setClassIndex(attributes.size() - 1);
        return header;
    }

    public static Instance toUnlabeledInstance(MatchFeatures features, Instances header) {
        Instance instance = toRawInstance(features, header);
        instance.setMissing(header.classIndex());
        return instance;
    }

    public static Instance toLabeledInstance(MatchFeatures features, Instances header) {
        Instance instance = toRawInstance(features, header);
        instance.setClassValue(features.isKnownMatch ? CLASS_MATCH : CLASS_NO_MATCH);
        return instance;
    }

    private static Instance toRawInstance(MatchFeatures features, Instances header) {
        double[] values = features.toArray();
        DenseInstance instance = new DenseInstance(header.numAttributes());
        for (int i = 0; i < values.length; i++) {
            instance.setValue(i, values[i]);
        }
        instance.setDataset(header);
        return instance;
    }
}