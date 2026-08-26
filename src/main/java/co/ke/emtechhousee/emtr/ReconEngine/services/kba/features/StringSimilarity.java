package co.ke.emtechhousee.emtr.ReconEngine.services.kba.features;

import org.apache.commons.text.similarity.JaroWinklerSimilarity;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;


public final class StringSimilarity {

    private static final JaroWinklerSimilarity JARO_WINKLER = new JaroWinklerSimilarity();
    private static final Pattern TOKEN_SPLIT = Pattern.compile("[^A-Za-z0-9]+");
    private static final Pattern DIGIT_RUN = Pattern.compile("\\d{6,}");

    private StringSimilarity() {
    }

    public static double jaroWinkler(String a, String b) {
        if (isBlank(a) || isBlank(b)) return 0.0;
        return JARO_WINKLER.apply(a.trim().toUpperCase(), b.trim().toUpperCase());
    }

    public static double jaccardTokens(String a, String b) {
        Set<String> tokensA = tokenize(a);
        Set<String> tokensB = tokenize(b);
        if (tokensA.isEmpty() || tokensB.isEmpty()) return 0.0;

        Set<String> intersection = new HashSet<>(tokensA);
        intersection.retainAll(tokensB);
        if (intersection.isEmpty()) return 0.0;

        Set<String> union = new HashSet<>(tokensA);
        union.addAll(tokensB);
        return (double) intersection.size() / union.size();
    }

    public static Set<String> tokenize(String s) {
        if (isBlank(s)) return Set.of();
        return new HashSet<>(Arrays.asList(TOKEN_SPLIT.split(s.trim().toUpperCase())));
    }
    
    public static Set<String> extractDigitRuns(String s) {
        Set<String> out = new HashSet<>();
        if (isBlank(s)) return out;
        Matcher m = DIGIT_RUN.matcher(s);
        while (m.find()) {
            out.add(m.group());
        }
        return out;
    }

    private static boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }
}