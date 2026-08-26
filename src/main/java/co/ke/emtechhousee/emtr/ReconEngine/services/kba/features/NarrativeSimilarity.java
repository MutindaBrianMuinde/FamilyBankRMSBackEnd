package co.ke.emtechhousee.emtr.ReconEngine.services.kba.features;

import org.apache.commons.text.similarity.CosineSimilarity;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;


public final class NarrativeSimilarity {

    private static final CosineSimilarity COSINE = new CosineSimilarity();
    private static final Pattern TOKEN_SPLIT = Pattern.compile("[^A-Za-z0-9]+");
    private static final Set<String> STOPWORDS = Set.of(
            "TRANSFER", "TRF", "PAYMENT", "PYMT", "ACCOUNT", "A", "AC", "TO", "FROM",
            "THE", "OF", "FOR", "AND", "CHARGE", "CHARGES", "FEE", "VAT", "EXCISE", "DUTY"
    );

    private NarrativeSimilarity() {
    }

    public static double cosine(String a, String b) {
        Map<CharSequence, Integer> vecA = termFrequencies(a);
        Map<CharSequence, Integer> vecB = termFrequencies(b);
        if (vecA.isEmpty() || vecB.isEmpty()) return 0.0;
        return COSINE.cosineSimilarity(vecA, vecB);
    }

    private static Map<CharSequence, Integer> termFrequencies(String text) {
        Map<CharSequence, Integer> freq = new HashMap<>();
        if (text == null || text.trim().isEmpty()) return freq;

        for (String token : TOKEN_SPLIT.split(text.trim().toUpperCase())) {
            if (token.length() < 2 || STOPWORDS.contains(token)) continue;
            freq.merge(token, 1, Integer::sum);
        }
        return freq;
    }
}