package co.ke.emtechhousee.emtr.ReconEngine.services.containslogic;

import java.util.*;
import java.util.function.Function;

public final class Matcher {
    private Matcher() {}

    public static <T> Map<Integer, Set<Integer>> match(List<T> textRecords, Set<Integer> textIndices, Function<T, Object> textField, List<T> patternRecords, Set<Integer> patternIndices, Function<T, Object> patternField, boolean bidirectional, boolean sameList) {
        Map<Integer, Set<Integer>> pairs = new HashMap<>();

        Index<Integer> patterns = Index.build(patternIndices
                .stream()
                .map(j -> Map.entry(z(patternField.apply(patternRecords.get(j))), j))
                .filter(z -> !z.getKey().isBlank())
        );

        if (!patterns.isEmpty()) {
            for (Integer i : textIndices) {
                String t = z(textField.apply(textRecords.get(i)));
                if(t.isBlank()) continue;
                for (Integer j : patterns.matches(t)) {
                    if (sameList && i.equals(j)) continue;
                    pairs.computeIfAbsent(i, k -> new HashSet<>()).add(j);
                }
            }
        }

        if (bidirectional) {
            Index<Integer> textNeedles = Index.build(textIndices
                    .stream()
                    .map(q -> Map.entry(z(textField.apply(textRecords.get(q))), q))
                    .filter(e -> !e.getKey().isBlank())
            );
            if (!textNeedles.isEmpty()) {
                for (Integer j : patternIndices) {
                    String txt = z(patternField.apply(patternRecords.get(j)));
                    if (txt.isBlank()) continue;
                    for (Integer i : textNeedles.matches(txt)) {
                        if (sameList && i.equals(j)) continue;
                        pairs.computeIfAbsent(i, k -> new HashSet<>()).add(j);
                    }
                }
            }
        }
        return pairs;
    }

    private static String z(Object o) {
        return o == null ? "" : o.toString().trim();
    }
}
