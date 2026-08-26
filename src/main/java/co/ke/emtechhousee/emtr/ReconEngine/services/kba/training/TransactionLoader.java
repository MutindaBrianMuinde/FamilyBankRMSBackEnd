package co.ke.emtechhousee.emtr.ReconEngine.services.kba.training;

import co.ke.emtechhousee.emtr.ManualExecution.Enums.ManualMatchStatus;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.TransactionsRepository;
import co.ke.emtechhousee.emtr.ReconEngine.services.kba.features.MatchFeatures;
import co.ke.emtechhousee.emtr.Utils.Consants.CONSTANTS;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Component
@RequiredArgsConstructor
public class TransactionLoader {

    private final TransactionsRepository transactionsRepository;
    private final PairingSampler pairingSampler;

    public static class VerifiedPair {
        public final Transactions core;
        public final Transactions thirdParty;
        public final String origin; // "AUTO_1TO1" | "MANUAL_1TO1"

        VerifiedPair(Transactions core, Transactions thirdParty, String origin) {
            this.core = core;
            this.thirdParty = thirdParty;
            this.origin = origin;
        }
    }

    public static class LoadResult {
        public final List<VerifiedPair> oneToOnePairs;
        public final List<MatchFeatures> manyToManyFeatures; // pre-built via TrainingPairSampler

        LoadResult(List<VerifiedPair> oneToOnePairs, List<MatchFeatures> manyToManyFeatures) {
            this.oneToOnePairs = oneToOnePairs;
            this.manyToManyFeatures = manyToManyFeatures;
        }
    }

    public LoadResult load(Long moduleTypeId, Integer lookbackDays) {
        Date sinceDate = lookbackDays == null ? null : java.sql.Date.valueOf(LocalDate.now().minusDays(lookbackDays));

        List<Transactions> autoMatched = fetchAutoMatched(moduleTypeId, sinceDate);
        List<Transactions> manualMatched = fetchManualMatched(moduleTypeId, sinceDate);

        List<VerifiedPair> oneToOne = new ArrayList<>();
        List<Transactions> manyToManyPool = new ArrayList<>();

        splitByGroupShape(autoMatched, oneToOne, manyToManyPool, "AUTO");
        splitByGroupShape(manualMatched, oneToOne, manyToManyPool, "MANUAL");

        List<MatchFeatures> manyToManyFeatures = manyToManyPool.isEmpty() ? List.of() : pairingSampler.buildTrainingSet(manyToManyPool, Transactions::getUniqueRef);

        return new LoadResult(oneToOne, manyToManyFeatures);
    }

    private List<Transactions> fetchAutoMatched(Long moduleTypeId, Date sinceDate) {
        if (sinceDate != null) {
            return transactionsRepository.findByModuleTypeIdAndStatusAndMatchDateGreaterThanEqualAndCorrespondingRefIsNotNull(moduleTypeId, CONSTANTS.MATCH, sinceDate);
        }
        return transactionsRepository.findByModuleTypeIdAndStatusAndMatchDateIsNotNullAndCorrespondingRefIsNotNull(moduleTypeId, CONSTANTS.MATCH);
    }

    private List<Transactions> fetchManualMatched(Long moduleTypeId, Date sinceDate) {
        List<Transactions> all = transactionsRepository.findByModuleTypeIdAndManualMatchStatusAndCorrespondingManualMatchTransactionIdIsNotNull(moduleTypeId, ManualMatchStatus.APPROVED);
        if (sinceDate == null) return all;
        return all.stream()
                .filter(t -> t.getMatchDate() != null && !t.getMatchDate().before(sinceDate))
                .collect(Collectors.toList());
    }

    private void splitByGroupShape(List<Transactions> matched, List<VerifiedPair> oneToOneOut, List<Transactions> manyToManyOut, String originPrefix) {
        Map<String, Transactions> byUniqueRef = new HashMap<>();
        for (Transactions t : matched) {
            if (t.getUniqueRef() != null) byUniqueRef.put(t.getUniqueRef(), t);
        }

        Set<String> seenPairKeys = new HashSet<>();

        for (Transactions t : matched) {
            String uniqueRef = t.getUniqueRef();
            String correspondingRef = t.getCorrespondingRef();
            if (uniqueRef == null || correspondingRef == null) continue;

            if (uniqueRef.equals(correspondingRef)) {
                manyToManyOut.add(t);
                continue;
            }

            Transactions partner = byUniqueRef.get(correspondingRef);
            if (partner == null) continue;

            String pairKey = uniqueRef.compareTo(correspondingRef) < 0 ? uniqueRef + ":" + correspondingRef : correspondingRef + ":" + uniqueRef;
            if (!seenPairKeys.add(pairKey)) continue;

            Transactions core = isCreditSide(t) ? t : partner;
            Transactions thirdParty = isCreditSide(t) ? partner : t;
            oneToOneOut.add(new VerifiedPair(core, thirdParty, originPrefix + "_1TO1"));
        }
    }

    private boolean isCreditSide(Transactions t) {
        String type = t.getTranType();
        return type != null && type.trim().toUpperCase().startsWith("C");
    }
}