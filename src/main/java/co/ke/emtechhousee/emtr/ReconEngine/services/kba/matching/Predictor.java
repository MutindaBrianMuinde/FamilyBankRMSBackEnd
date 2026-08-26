package co.ke.emtechhousee.emtr.ReconEngine.services.kba.matching;

import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.ReconEngine.services.kba.events.MatchEvent;
import co.ke.emtechhousee.emtr.ReconEngine.services.kba.config.PredictiveProperties;
import co.ke.emtechhousee.emtr.ReconEngine.services.kba.features.FeatureVectorizer;
import co.ke.emtechhousee.emtr.ReconEngine.services.kba.features.MatchFeatureExtractor;
import co.ke.emtechhousee.emtr.ReconEngine.services.kba.features.MatchFeatures;
import co.ke.emtechhousee.emtr.ReconEngine.services.kba.features.TransactionAggregator;
import co.ke.emtechhousee.emtr.ReconEngine.services.kba.model.ModelRegistry;
import co.ke.emtechhousee.emtr.Utils.Consants.CONSTANTS;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import weka.classifiers.Classifier;
import weka.core.Instance;
import weka.core.Instances;

import java.util.*;


@Slf4j
@Service
@RequiredArgsConstructor
public class Predictor {

    private final ModelRegistry registry;
    private final PredictiveProperties properties;
    private final MatchFeatureExtractor extractor;
    private final BlockingCandidateGenerator blockingCandidateGenerator;
    private final TransactionAggregator aggregator;
    private final SubsetSumMatcher subsetSumMatcher;
    private final ApplicationEventPublisher eventPublisher;

    public static class PredictionOutcome {
        public final List<Transactions> stillUnmatchedCore = new ArrayList<>();
        public final List<Transactions> stillUnmatchedThirdParty = new ArrayList<>();
        public final List<Transactions> resolvedTransactions = new ArrayList<>();
        public int nettedCount = 0;
        public int autoMatchedCount = 0;
        public int draftGroupedCount = 0;
    }

    public PredictionOutcome predict(Long moduleTypeId, boolean hasManyToManyMatching,
                                     List<Transactions> unmatchedCore, List<Transactions> unmatchedThirdParty,
                                     Date processingDate) {

        PredictionOutcome outcome = new PredictionOutcome();

        var loadedModel = registry.getModel(moduleTypeId);
        if (loadedModel.isEmpty()) {
            log.debug("No predictive model loaded for moduleTypeId={} — passing {} core / {} thirdParty " +
                    "through untouched.", moduleTypeId, unmatchedCore.size(), unmatchedThirdParty.size());
            outcome.stillUnmatchedCore.addAll(unmatchedCore);
            outcome.stillUnmatchedThirdParty.addAll(unmatchedThirdParty);
            return outcome;
        }

        Map<String, List<Transactions>> coreBuckets = blockingCandidateGenerator.bucket(unmatchedCore);
        Map<String, List<Transactions>> tpBuckets = blockingCandidateGenerator.bucket(unmatchedThirdParty);

        Set<String> allBucketKeys = new LinkedHashSet<>();
        allBucketKeys.addAll(coreBuckets.keySet());
        allBucketKeys.addAll(tpBuckets.keySet());

        int draftGroupCounter = 0;

        for (String bucketKey : allBucketKeys) {
            List<Transactions> coreBucket = coreBuckets.getOrDefault(bucketKey, List.of());
            List<Transactions> tpBucket = tpBuckets.getOrDefault(bucketKey, List.of());

            if (coreBucket.isEmpty() || tpBucket.isEmpty()) {
                outcome.stillUnmatchedCore.addAll(coreBucket);
                outcome.stillUnmatchedThirdParty.addAll(tpBucket);
                continue;
            }


            TransactionAggregator.AggregationResult coreAgg = aggregator.aggregate(coreBucket);
            TransactionAggregator.AggregationResult tpAgg = aggregator.aggregate(tpBucket);

            Map<Transactions, List<Transactions>> membersOf = new IdentityHashMap<>();
            membersOf.putAll(coreAgg.membersOf);
            membersOf.putAll(tpAgg.membersOf);

            List<Transactions> coreLogical = coreAgg.logicalGroups;
            List<Transactions> tpLogical = tpAgg.logicalGroups;

            log.debug("Bucket '{}' for moduleTypeId={}: {} core raw -> {} logical, {} thirdParty raw -> {} logical",
                    bucketKey, moduleTypeId, coreBucket.size(), coreLogical.size(), tpBucket.size(), tpLogical.size());

            List<Transactions> residualCoreLogical;
            List<Transactions> residualTpLogical;

            if (hasManyToManyMatching) {
                SubsetSumMatcher.Result netResult = subsetSumMatcher.match(coreLogical, tpLogical);
                for (SubsetSumMatcher.NettedGroup group : netResult.groups) {
                    List<Transactions> realCore = new ArrayList<>();
                    List<Transactions> realThirdParty = new ArrayList<>();
                    for (Transactions logical : group.members) {
                        List<Transactions> real = membersOf.getOrDefault(logical, List.of(logical));
                        if (coreAgg.membersOf.containsKey(logical)) realCore.addAll(real);
                        else realThirdParty.addAll(real);
                    }
                    finalizeConfirmedMatch(realCore, realThirdParty, processingDate,
                            "Netted by predictive matching (deterministic subset-sum, "
                                    + realCore.size() + " core + " + realThirdParty.size() + " thirdParty rows)");
                    outcome.nettedCount += realCore.size() + realThirdParty.size();
                    outcome.resolvedTransactions.addAll(realCore);
                    outcome.resolvedTransactions.addAll(realThirdParty);
                }
                residualCoreLogical = netResult.residualCore;
                residualTpLogical = netResult.residualThirdParty;
            } else {
                residualCoreLogical = coreLogical;
                residualTpLogical = tpLogical;
            }

            if (residualCoreLogical.isEmpty() || residualTpLogical.isEmpty()) {
                explodeAndAddUnmatched(residualCoreLogical, membersOf, outcome.stillUnmatchedCore);
                explodeAndAddUnmatched(residualTpLogical, membersOf, outcome.stillUnmatchedThirdParty);
                continue;
            }

            if (residualCoreLogical.size() > properties.getBlocking().getMaxCandidatesPerTransaction()
                    || residualTpLogical.size() > properties.getBlocking().getMaxCandidatesPerTransaction()) {
                explodeAndAddUnmatched(residualCoreLogical, membersOf, outcome.stillUnmatchedCore);
                explodeAndAddUnmatched(residualTpLogical, membersOf, outcome.stillUnmatchedThirdParty);
                continue;
            }

            draftGroupCounter = scoreAndAssign(moduleTypeId, residualCoreLogical, residualTpLogical, membersOf, loadedModel.get(), processingDate, outcome, draftGroupCounter);
        }

        log.info("moduleTypeId={}: predictive matching resolved {} netted, {} ML-auto-matched, {} draft-grouped " +
                        "(real rows); {} core / {} thirdParty remain unmatched.",
                moduleTypeId, outcome.nettedCount, outcome.autoMatchedCount, outcome.draftGroupedCount,
                outcome.stillUnmatchedCore.size(), outcome.stillUnmatchedThirdParty.size());

        return outcome;
    }

    private int scoreAndAssign(Long moduleTypeId, List<Transactions> coreLogical, List<Transactions> tpLogical, Map<Transactions, List<Transactions>> membersOf, ModelRegistry.LoadedModel model, Date processingDate, PredictionOutcome outcome, int draftGroupCounter) {

        Classifier classifier = model.classifier();
        Instances header = model.header();

        double[][] costMatrix = new double[coreLogical.size()][tpLogical.size()];
        double[][] scoreMatrix = new double[coreLogical.size()][tpLogical.size()];
        var blocking = properties.getBlocking();

        try {
            for (int i = 0; i < coreLogical.size(); i++) {
                for (int j = 0; j < tpLogical.size(); j++) {
                    Transactions c = coreLogical.get(i);
                    Transactions t = tpLogical.get(j);

                    if (!blockingCandidateGenerator.withinWindow(c, t, blocking)) {
                        costMatrix[i][j] = CostSolver.SENTINEL;
                        continue;
                    }

                    MatchFeatures features = extractor.extract(c, t);
                    Instance instance = FeatureVectorizer.toUnlabeledInstance(features, header);
                    double[] distribution = classifier.distributionForInstance(instance);
                    double matchProbability = distribution[header.classAttribute().indexOfValue(FeatureVectorizer.CLASS_MATCH)];

                    scoreMatrix[i][j] = matchProbability;
                    costMatrix[i][j] = 1.0 - matchProbability;
                }
            }
        } catch (Exception e) {
            log.error("Feature scoring failed for moduleTypeId={} — leaving {} core / {} thirdParty logical " +
                    "groups (and their real members) unmatched.", moduleTypeId, coreLogical.size(), tpLogical.size(), e);
            explodeAndAddUnmatched(coreLogical, membersOf, outcome.stillUnmatchedCore);
            explodeAndAddUnmatched(tpLogical, membersOf, outcome.stillUnmatchedThirdParty);
            return draftGroupCounter;
        }

        int[] assignment = CostSolver.solve(costMatrix);

        boolean[] coreAssigned = new boolean[coreLogical.size()];
        boolean[] tpAssigned = new boolean[tpLogical.size()];

        for (int i = 0; i < assignment.length; i++) {
            int j = assignment[i];
            if (j < 0 || j >= tpLogical.size()) continue;
            if (costMatrix[i][j] >= CostSolver.SENTINEL / 2) continue;

            double score = scoreMatrix[i][j];
            Transactions coreLog = coreLogical.get(i);
            Transactions tpLog = tpLogical.get(j);
            List<Transactions> realCore = membersOf.getOrDefault(coreLog, List.of(coreLog));
            List<Transactions> realThirdParty = membersOf.getOrDefault(tpLog, List.of(tpLog));

            if (score >= properties.getAutoMatchThreshold()) {
                finalizeConfirmedMatch(realCore, realThirdParty, processingDate,
                        String.format("ML-matched by predictive matching, score=%.3f", score));
                publishConfirmedMatchEvents(realCore, realThirdParty, moduleTypeId);
                outcome.resolvedTransactions.addAll(realCore);
                outcome.resolvedTransactions.addAll(realThirdParty);
                coreAssigned[i] = true;
                tpAssigned[j] = true;
                outcome.autoMatchedCount += realCore.size() + realThirdParty.size();
            } else if (score >= properties.getDraftReviewThreshold()) {
                draftGroupCounter++;
                finalizeDraftReview(realCore, realThirdParty, moduleTypeId, draftGroupCounter, score);
                outcome.resolvedTransactions.addAll(realCore);
                outcome.resolvedTransactions.addAll(realThirdParty);
                coreAssigned[i] = true;
                tpAssigned[j] = true;
                outcome.draftGroupedCount += realCore.size() + realThirdParty.size();
            }
        }

        for (int i = 0; i < coreLogical.size(); i++) {
            if (!coreAssigned[i]) {
                outcome.stillUnmatchedCore.addAll(membersOf.getOrDefault(coreLogical.get(i), List.of(coreLogical.get(i))));
            }
        }
        for (int j = 0; j < tpLogical.size(); j++) {
            if (!tpAssigned[j]) {
                outcome.stillUnmatchedThirdParty.addAll(membersOf.getOrDefault(tpLogical.get(j), List.of(tpLogical.get(j))));
            }
        }

        return draftGroupCounter;
    }

    private void finalizeConfirmedMatch(List<Transactions> realCoreRows, List<Transactions> realThirdPartyRows,
                                        Date processingDate, String description) {
        boolean isPairwise = realCoreRows.size() == 1 && realThirdPartyRows.size() == 1;

        if (isPairwise) {
            Transactions core = realCoreRows.getFirst();
            Transactions thirdParty = realThirdPartyRows.getFirst();

            core.setStatus(CONSTANTS.MATCH);
            core.setMatchDate(processingDate);
            core.setCorrespondingRef(thirdParty.getUniqueRef());
            core.setDescription(description);

            thirdParty.setStatus(CONSTANTS.MATCH);
            thirdParty.setMatchDate(processingDate);
            thirdParty.setCorrespondingRef(core.getUniqueRef());
            thirdParty.setDescription(description);
        } else {
            String groupRef = UUID.randomUUID().toString();
            for (Transactions t : realCoreRows) {
                t.setStatus(CONSTANTS.MATCH);
                t.setMatchDate(processingDate);
                t.setUniqueRef(groupRef);
                t.setCorrespondingRef(groupRef);
                t.setDescription(description);
            }
            for (Transactions t : realThirdPartyRows) {
                t.setStatus(CONSTANTS.MATCH);
                t.setMatchDate(processingDate);
                t.setUniqueRef(groupRef);
                t.setCorrespondingRef(groupRef);
                t.setDescription(description);
            }
        }
    }


    private void finalizeDraftReview(List<Transactions> realCoreRows, List<Transactions> realThirdPartyRows,
                                     Long moduleTypeId, int groupNumber, double score) {
        String status = "PRED_MATCH_" + moduleTypeId + "_" + groupNumber;
        String description = String.format("Predictive match candidate, score=%.3f — below auto-match " +
                "threshold, needs manual verification.", score);

        for (Transactions t : realCoreRows) {
            t.setStatus(status);
            t.setDescription(description);
        }
        for (Transactions t : realThirdPartyRows) {
            t.setStatus(status);
            t.setDescription(description);
        }
    }

    private void publishConfirmedMatchEvents(List<Transactions> realCoreRows, List<Transactions> realThirdPartyRows,
                                             Long moduleTypeId) {
        if (realCoreRows.size() == 1 && realThirdPartyRows.size() == 1) {
            eventPublisher.publishEvent(new MatchEvent(this, realCoreRows.getFirst(), realThirdPartyRows.getFirst(), moduleTypeId, "AUTO_ML"));
            return;
        }

        List<Transactions> credits = new ArrayList<>();
        List<Transactions> debits = new ArrayList<>();
        for (Transactions t : realCoreRows) (isCreditType(t) ? credits : debits).add(t);
        for (Transactions t : realThirdPartyRows) (isCreditType(t) ? credits : debits).add(t);

        for (Transactions c : credits) {
            for (Transactions d : debits) {
                eventPublisher.publishEvent(new MatchEvent(this, c, d, moduleTypeId, "AUTO_ML_MANYTOMANY"));
            }
        }
    }

    private boolean isCreditType(Transactions t) {
        return t.getTranType() != null && t.getTranType().trim().toUpperCase().startsWith("C");
    }

    private void explodeAndAddUnmatched(List<Transactions> logicalGroups, Map<Transactions, List<Transactions>> membersOf,
                                        List<Transactions> target) {
        for (Transactions logical : logicalGroups) {
            target.addAll(membersOf.getOrDefault(logical, List.of(logical)));
        }
    }
}