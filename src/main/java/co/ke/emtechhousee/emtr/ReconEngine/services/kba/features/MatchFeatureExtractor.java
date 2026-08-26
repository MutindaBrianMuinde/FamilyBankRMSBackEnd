package co.ke.emtechhousee.emtr.ReconEngine.services.kba.features;

import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Date;
import java.util.Set;


@Component
public class MatchFeatureExtractor {

    public MatchFeatures extract(Transactions core, Transactions thirdParty) {
        MatchFeatures f = new MatchFeatures();

        f.amountProximity = amountProximity(core.getTranAmount(), thirdParty.getTranAmount());
        f.amountRatio = amountRatio(core.getTranAmount(), thirdParty.getTranAmount());
        f.narrativeCosineSim = NarrativeSimilarity.cosine(
                firstNonBlank(core.getTranRemarks(), core.getTranParticular()),
                firstNonBlank(thirdParty.getTranRemarks(), thirdParty.getTranParticular()));
        f.refNoSimilarity = refNoSimilarity(core, thirdParty);
        f.receiverSenderProximity = receiverSenderProximity(core, thirdParty);
        f.dateProximity = dateProximity(core.getTranDate(), thirdParty.getTranDate());
        f.branchMatch = stringsEqual(core.getBranch(), thirdParty.getBranch()) ? 1.0 : 0.0;
        f.currencyMatch = stringsEqual(core.getTransactionCurrency(), thirdParty.getTransactionCurrency()) ? 1.0 : 0.0;
        f.typeOpposite = typeOpposite(core.getTranType(), thirdParty.getTranType());
        f.accountHint = accountHint(core, thirdParty);

        return f;
    }


    private double amountProximity(BigDecimal a, BigDecimal b) {
        if (a == null || b == null) return 0.0;
        double x = a.abs().doubleValue();
        double y = b.abs().doubleValue();
        double max = Math.max(x, y);
        if (max == 0.0) return 1.0; // both zero
        return 1.0 - (Math.abs(x - y) / max);
    }

    private double amountRatio(BigDecimal a, BigDecimal b) {
        if (a == null || b == null) return 0.0;
        double x = a.abs().doubleValue();
        double y = b.abs().doubleValue();
        double max = Math.max(x, y);
        if (max == 0.0) return 1.0;
        double min = Math.min(x, y);
        return min / max;
    }

    private double refNoSimilarity(Transactions core, Transactions thirdParty) {
        String a = firstNonBlank(core.getRefNum(), core.getTranId(), core.getRrn());
        String b = firstNonBlank(thirdParty.getRefNum(), thirdParty.getTranId(), thirdParty.getRrn());
        return StringSimilarity.jaroWinkler(a, b);
    }

    private double receiverSenderProximity(Transactions core, Transactions thirdParty) {
        String narrativeA = firstNonBlank(core.getTranRemarks(), core.getTranParticular());
        String narrativeB = firstNonBlank(thirdParty.getTranRemarks(), thirdParty.getTranParticular());

        Set<String> digitsA = StringSimilarity.extractDigitRuns(narrativeA);
        Set<String> digitsB = StringSimilarity.extractDigitRuns(narrativeB);

        // also fold in the actual structured account fields, not just narrative mentions
        addIfPresent(digitsA, core.getCustomerAccount(), core.getAccountNumber(), core.getStatementAccount());
        addIfPresent(digitsB, thirdParty.getCustomerAccount(), thirdParty.getAccountNumber(), thirdParty.getStatementAccount());

        if (digitsA.isEmpty() || digitsB.isEmpty()) return 0.0;

        long overlap = digitsA.stream().filter(digitsB::contains).count();
        if (overlap == 0) return 0.0;

        boolean bothSidesHaveIndependentMentions = digitsA.size() > 1 && digitsB.size() > 1;
        return (bothSidesHaveIndependentMentions && overlap > 1) ? 1.0 : 0.5;
    }

    private void addIfPresent(Set<String> set, String... values) {
        for (String v : values) {
            if (v != null && v.trim().length() >= 6) {
                set.add(v.trim());
            }
        }
    }

    private double dateProximity(Date a, Date b) {
        if (a == null || b == null) return 0.0;
        long diffMs = Math.abs(a.getTime() - b.getTime());
        double days = diffMs / (1000.0 * 60 * 60 * 24);
        return 1.0 / (1.0 + days);
    }

    private double typeOpposite(String coreType, String tpType) {
        if (coreType == null || tpType == null) return 0.0;
        boolean coreIsCredit = coreType.trim().toUpperCase().startsWith("C");
        boolean tpIsCredit = tpType.trim().toUpperCase().startsWith("C");
        return (coreIsCredit != tpIsCredit) ? 1.0 : 0.0;
    }

    private double accountHint(Transactions core, Transactions thirdParty) {
        String a = firstNonBlank(core.getStatementAccount(), core.getCustomerAccount(), core.getAccountNumber());
        String b = firstNonBlank(thirdParty.getStatementAccount(), thirdParty.getCustomerAccount(), thirdParty.getAccountNumber());
        if (a == null || b == null) return 0.0;
        a = a.trim();
        b = b.trim();
        int minLen = Math.min(a.length(), b.length());
        if (minLen < 4) return 0.0;
        boolean suffixMatch = a.substring(a.length() - 4).equals(b.substring(b.length() - 4));
        return suffixMatch ? 1.0 : 0.0;
    }

    private boolean stringsEqual(String a, String b) {
        if (a == null && b == null) return true;
        if (a == null || b == null) return false;
        return a.trim().equalsIgnoreCase(b.trim());
    }

    private String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.trim().isEmpty()) return v;
        }
        return null;
    }
}