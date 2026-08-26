package co.ke.emtechhousee.emtr.ReconEngine.services.kba.matching;

import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.ReconEngine.services.kba.config.PredictiveProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;


@Component
public class BlockingCandidateGenerator {

    private static final String GLOBAL_BUCKET = "__GLOBAL__";

    public Map<String, List<Transactions>> bucket(List<Transactions> transactions) {
        Map<String, List<Transactions>> buckets = new LinkedHashMap<>();
        for (Transactions t : transactions) {
            String key = bucketKey(t);
            buckets.computeIfAbsent(key, k -> new ArrayList<>()).add(t);
        }
        return buckets;
    }

    private String bucketKey(Transactions t) {
        String branch = t.getBranch();
        return (branch == null || branch.trim().isEmpty()) ? GLOBAL_BUCKET : branch.trim().toUpperCase();
    }


    public boolean withinWindow(Transactions a, Transactions b, PredictiveProperties.Blocking blocking) {
        if (a.getTranAmount() == null || b.getTranAmount() == null) return false;

        double amtA = a.getTranAmount().abs().doubleValue();
        double amtB = b.getTranAmount().abs().doubleValue();
        double max = Math.max(amtA, amtB);
        if (max > 0) {
            double diffRatio = Math.abs(amtA - amtB) / max;
            if (diffRatio > blocking.getAmountWindowPercent()) return false;
        }

        if (a.getTranDate() != null && b.getTranDate() != null) {
            long diffDays = Math.abs(a.getTranDate().getTime() - b.getTranDate().getTime()) / (1000L * 60 * 60 * 24);
            return diffDays <= blocking.getDateWindowDays();
        }

        return true;
    }
}