package co.ke.emtechhousee.emtr.ReconEngine.services.kba.features;


public class MatchFeatures {

    public double amountProximity;

    public double amountRatio;

    public double narrativeCosineSim;

    public double refNoSimilarity;

    public double receiverSenderProximity;

    public double dateProximity;

    public double branchMatch;

    public double currencyMatch;

    public double typeOpposite;

    public double accountHint;

    public transient boolean isKnownMatch;

    public static final String[] ATTRIBUTE_NAMES = {
            "amountProximity", "amountRatio", "narrativeCosineSim", "refNoSimilarity",
            "receiverSenderProximity", "dateProximity", "branchMatch", "currencyMatch",
            "typeOpposite", "accountHint"
    };

    public double[] toArray() {
        return new double[]{
                amountProximity, amountRatio, narrativeCosineSim, refNoSimilarity,
                receiverSenderProximity, dateProximity, branchMatch, currencyMatch,
                typeOpposite, accountHint
        };
    }
}