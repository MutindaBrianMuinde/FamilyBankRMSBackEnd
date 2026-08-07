package co.ke.emtechhousee.emtr.ReconEngine.services.containslogic;

import java.util.*;
import java.util.stream.Stream;

public final class Index<K> {
    private static final int ROOT = 0;
    private final List<Map<Character, Integer>> offspring = new ArrayList<>();
    private final List<Integer> fail = new ArrayList<>();
    private final List<Set<K>> output = new ArrayList<>();

    private Index() {
        offspring.add(new HashMap<>());
        fail.add(ROOT);
        output.add(Collections.emptySet());
    }

    public static <K> Index<K> build(Stream<Map.Entry<String, K>> patterns) {
        Index<K> idx = new Index<>();
        patterns.forEach(e -> {
            if (e.getKey() == null) return;
            String norm = e.getKey().toLowerCase();
            if (!norm.isBlank()) {
                idx.insert(norm, e.getValue());
            }
        });

        idx.buildFailureLinks();
        return idx;
    }

    public static <K> Index<K> empty() {
        Index<K> idx = new Index<>();
        idx.buildFailureLinks();
        return idx;
    }

    private void buildFailureLinks() {
        Deque<Integer> deque = new ArrayDeque<>();
        for (int child : offspring.get(ROOT).values()) {
            fail.set(child, ROOT);
            deque.add(child);
        }

        while (!deque.isEmpty()) {
            int cur = deque.poll();
            for (Map.Entry<Character, Integer> e : offspring.get(cur).entrySet()) {
                char c = e.getKey();
                int child = e.getValue();

                int f = fail.get(cur);

                while (f != ROOT && !offspring.get(f).containsKey(c)) {
                    f = fail.get(f);
                }

                Integer viaFail = offspring.get(f).get(c);
                int failNode = (viaFail != null && viaFail != child) ? viaFail : ROOT;
                fail.set(child, failNode);
                output.get(child).addAll(output.get(failNode));
                deque.add(child);
            }
        }
    }

    private void insert(String pattern, K payload) {
        int node = ROOT;
        for (int i = 0; i < pattern.length(); i++) {
            char c = pattern.charAt(i);
            Integer existing = offspring.get(node).get(c);
            int next;
            if (existing != null) {
                next = existing;
            } else {
                offspring.add(new HashMap<>());
                fail.add(ROOT);
                output.add(new HashSet<>());
                next = offspring.size() - 1;
                offspring.get(node).put(c, next);
            }
            node = next;
        }
        output.get(node).add(payload);
    }

    public Set<K> matches (String text) {
        if (text == null || text.isBlank() || isEmpty()) {
            return Collections.emptySet();
        }

        String norm = text.toLowerCase();
        Set<K> results = null;
        int node = ROOT;

        for (int i = 0; i < norm.length(); i++) {
            char c = norm.charAt(i);
            while (node != ROOT && !offspring.get(node).containsKey(c)) {
                node = fail.get(node);
            }
            Integer next = offspring.get(node).get(c);
            node = (next != null) ? next : ROOT;

            Set<K> hit = output.get(node);
            if (!hit.isEmpty()) {
                if (results == null) results = new HashSet<>();
                results.addAll(hit);
            }
        }
        return results == null ? Collections.emptySet() : results;

    }

    public boolean isEmpty() {
        return offspring.size() == 1;
    }
}
