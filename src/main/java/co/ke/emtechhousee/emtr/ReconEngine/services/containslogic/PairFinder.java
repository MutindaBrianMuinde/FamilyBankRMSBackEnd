package co.ke.emtechhousee.emtr.ReconEngine.services.containslogic;

import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Stream;

public final class PairFinder {
    private final Index<Transactions> tpValues;
    private final Map<Transactions, Set<Transactions>> tpToCore;

    public PairFinder(Index<Transactions> tpValues, Map<Transactions, Set<Transactions>> tpToCore) {
        this.tpValues = tpValues;
        this.tpToCore = tpToCore;
    }

    public static PairFinder build(Stream<Transactions> core, Collection<Transactions> tp, Function<Transactions, Object> cFn, Function<Transactions, Object> tFn) {
        Index<Transactions> tpIndex = Index.build(tp.stream().map(t -> Map.entry(s(tFn.apply(t)), t)));

        List<Transactions> coreList = new ArrayList<>();
        core.forEach(coreList::add);
        Index<Transactions> coreIdx = Index.build(coreList.stream().map(c -> Map.entry(s(cFn.apply(c)), c)));

        Map<Transactions, Set<Transactions>> tpToCore = new HashMap<>();
        if (!coreIdx.isEmpty()) {
            for (Transactions t : tp) {
                String tpValue = s(tFn.apply(t));
                if(tpValue.isBlank()) continue;
                for (Transactions coreT : coreIdx.matches(tpValue)) {
                    tpToCore.computeIfAbsent(coreT, k -> new HashSet<>()).add(t);
                }
            }
        }

        return new PairFinder(tpIndex, tpToCore);
    }

    private static String s (Object o) {
        return o == null ? "" : o.toString();
    }

    public Set<Transactions> candidates(Transactions c, Object cv) {
        Set<Transactions> r = new HashSet<>(tpValues.matches(s(cv)));
        Set<Transactions> rv = tpToCore.get(c);
        if (rv != null) r.addAll(rv);
        return r;
    }
}
