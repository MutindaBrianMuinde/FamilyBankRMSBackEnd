package co.ke.emtechhousee.emtr.ReconEngine.services.containslogic;

import java.util.IdentityHashMap;
import java.util.Map;

public final class DisjointSet<T> {

    private final Map<T, T> origin = new IdentityHashMap<>();
    private final Map<T, Integer> rank = new IdentityHashMap<>();

    public void makeSet(T x) {
        origin.putIfAbsent(x, x);
        rank.putIfAbsent(x, 0);
    }

    public T find(T x) {
        T p = origin.get(x);
        if (p == null) {
            throw new IllegalStateException("makeSet() was never called for this element");
        }
        if (p != x) {
            T root = find(p);
            origin.put(x, root);
            return root;
        }
        return x;
    }

    public void union(T a, T b) {
        T ra = find(a);
        T rb = find(b);
        if (ra == rb) return;

        int rankA = rank.get(ra);
        int rankB = rank.get(rb);
        if (rankA < rankB) {
            origin.put(ra, rb);
        } else if (rankA > rankB) {
            origin.put(rb, ra);
        } else {
            origin.put(rb, ra);
            rank.put(ra, rankA + 1);
        }
    }
}