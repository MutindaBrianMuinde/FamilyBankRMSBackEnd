package co.ke.emtechhousee.emtr.ReconEngine.services.kba.training;

import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.ReconEngine.services.kba.config.PredictiveProperties;
import co.ke.emtechhousee.emtr.ReconEngine.services.kba.features.MatchFeatureExtractor;
import co.ke.emtechhousee.emtr.ReconEngine.services.kba.features.MatchFeatures;
import co.ke.emtechhousee.emtr.ReconEngine.services.kba.features.TransactionAggregator;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.Function;
import java.util.stream.Collectors;


@Component
public class PairingSampler {

    private final MatchFeatureExtractor extractor;
    private final PredictiveProperties properties;
    private final TransactionAggregator aggregator;

    public PairingSampler(MatchFeatureExtractor extractor, PredictiveProperties properties, TransactionAggregator aggregator) {
        this.extractor = extractor;
        this.properties = properties;
        this.aggregator = aggregator;
    }

    public List<MatchFeatures> buildTrainingSet(List<Transactions> labeledTransactions,
                                                Function<Transactions, String> groupKeyFn) {
        Random random = new Random(properties.getRandomSeed());

        Map<String, List<Transactions>> groups = labeledTransactions.stream()
                .filter(t -> isVerifiedMatchGroupKey(groupKeyFn.apply(t)))
                .collect(Collectors.groupingBy(groupKeyFn));

        Map<String, List<Transactions>> logicalCreditsByGroup = new LinkedHashMap<>();
        Map<String, List<Transactions>> logicalDebitsByGroup = new LinkedHashMap<>();
        Map<Transactions, String> logicalGroupOf = new IdentityHashMap<>();

        for (Map.Entry<String, List<Transactions>> entry : groups.entrySet()) {
            String groupKey = entry.getKey();
            List<Transactions> members = entry.getValue();
            if (members.size() < 2) continue;

            List<Transactions> credits = members.stream().filter(this::isCredit).collect(Collectors.toList());
            List<Transactions> debits = members.stream().filter(t -> !isCredit(t)).collect(Collectors.toList());

            TransactionAggregator.AggregationResult creditAgg = aggregator.aggregate(credits);
            TransactionAggregator.AggregationResult debitAgg = aggregator.aggregate(debits);

            logicalCreditsByGroup.put(groupKey, creditAgg.logicalGroups);
            logicalDebitsByGroup.put(groupKey, debitAgg.logicalGroups);
            for (Transactions t : creditAgg.logicalGroups) logicalGroupOf.put(t, groupKey);
            for (Transactions t : debitAgg.logicalGroups) logicalGroupOf.put(t, groupKey);
        }

        List<MatchFeatures> positives = buildPositives(logicalCreditsByGroup, logicalDebitsByGroup);
        List<MatchFeatures> negatives = buildNegatives(logicalCreditsByGroup, logicalDebitsByGroup, logicalGroupOf, positives.size() * Math.max(properties.getNegativesPerPositive(), 1), random);

        List<MatchFeatures> all = new ArrayList<>(positives.size() + negatives.size());
        all.addAll(positives);
        all.addAll(negatives);
        return all;
    }

    public static boolean isVerifiedMatchGroupKey(String status) {
        if (status == null) return false;
        String s = status.trim();
        if (s.isEmpty()) return false;
        if (s.equalsIgnoreCase("PENDING")) return false;
        if (s.toUpperCase().startsWith("PRED_MATCH")) return false;
        if (s.toUpperCase().startsWith("DRAFT_REVIEW")) return false;
        return true;
    }


    public List<MatchFeatures> buildTrainingSetFromPairs(List<TransactionLoader.VerifiedPair> verifiedPairs) {
        Random random = new Random(properties.getRandomSeed());

        List<MatchFeatures> positives = new ArrayList<>(verifiedPairs.size());
        for (TransactionLoader.VerifiedPair pair : verifiedPairs) {
            MatchFeatures f = extractor.extract(pair.core, pair.thirdParty);
            f.isKnownMatch = true;
            positives.add(f);
        }

        int targetNegatives = positives.size() * Math.max(properties.getNegativesPerPositive(), 1);
        List<MatchFeatures> negatives = new ArrayList<>(targetNegatives);

        if (verifiedPairs.size() >= 2) {
            int attempts = 0;
            int maxAttempts = targetNegatives * 20;
            while (negatives.size() < targetNegatives && attempts < maxAttempts) {
                attempts++;
                TransactionLoader.VerifiedPair a = verifiedPairs.get(random.nextInt(verifiedPairs.size()));
                TransactionLoader.VerifiedPair b = verifiedPairs.get(random.nextInt(verifiedPairs.size()));
                if (a == b) continue;

                MatchFeatures f = extractor.extract(a.core, b.thirdParty);
                f.isKnownMatch = false;
                negatives.add(f);
            }
        }

        List<MatchFeatures> all = new ArrayList<>(positives.size() + negatives.size());
        all.addAll(positives);
        all.addAll(negatives);
        return all;
    }

    private List<MatchFeatures> buildPositives(Map<String, List<Transactions>> logicalCreditsByGroup,
                                               Map<String, List<Transactions>> logicalDebitsByGroup) {
        List<MatchFeatures> positives = new ArrayList<>();

        for (String groupKey : logicalCreditsByGroup.keySet()) {
            List<Transactions> credits = logicalCreditsByGroup.get(groupKey);
            List<Transactions> debits = logicalDebitsByGroup.getOrDefault(groupKey, List.of());

            for (Transactions c : credits) {
                for (Transactions d : debits) {
                    MatchFeatures f = extractor.extract(c, d);
                    f.isKnownMatch = true;
                    positives.add(f);
                }
            }
        }
        return positives;
    }

    private List<MatchFeatures> buildNegatives(Map<String, List<Transactions>> logicalCreditsByGroup,
                                               Map<String, List<Transactions>> logicalDebitsByGroup,
                                               Map<Transactions, String> logicalGroupOf,
                                               int targetCount, Random random) {
        List<MatchFeatures> negatives = new ArrayList<>();
        if (targetCount <= 0) return negatives;
        if (logicalCreditsByGroup.size() < 2) return negatives;

        List<Transactions> allCredits = logicalCreditsByGroup.values().stream()
                .flatMap(List::stream).toList();
        List<Transactions> allDebits = logicalDebitsByGroup.values().stream()
                .flatMap(List::stream).toList();

        if (allCredits.isEmpty() || allDebits.isEmpty()) return negatives;

        int attempts = 0;
        int maxAttempts = targetCount * 20;

        while (negatives.size() < targetCount && attempts < maxAttempts) {
            attempts++;
            Transactions c = allCredits.get(random.nextInt(allCredits.size()));
            Transactions d = allDebits.get(random.nextInt(allDebits.size()));

            if (logicalGroupOf.get(c).equals(logicalGroupOf.get(d))) continue;

            MatchFeatures f = extractor.extract(c, d);
            f.isKnownMatch = false;
            negatives.add(f);
        }

        return negatives;
    }

    private boolean isCredit(Transactions t) {
        String type = t.getTranType();
        return type != null && type.trim().toUpperCase().startsWith("C");
    }
}