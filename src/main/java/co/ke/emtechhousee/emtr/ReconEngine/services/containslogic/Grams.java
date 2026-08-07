package co.ke.emtechhousee.emtr.ReconEngine.services.containslogic;

import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.Operator;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.TransactionPairIdentifier;
import co.ke.emtechhousee.emtr.exceptions.custom.InvalidConfigException;

import java.util.*;
import java.util.function.BiFunction;
import java.util.function.Function;

public final class Grams {
    private final BiFunction<Transactions, String, Object> fieldAccessor;
    private final BiFunction<TransactionPairIdentifier, Object, String> keyForTpi;

    @FunctionalInterface
    public interface Test {
        boolean test(String src, String dst, String regex, Integer group);
    }

    public Grams(BiFunction<Transactions, String, Object> fieldAccessor, BiFunction<TransactionPairIdentifier, Object, String> keyForTpi, Function<Object, String> safeLower, Function<String, Set<String>> ngrams3, Test test) {
        this.fieldAccessor = fieldAccessor;
        this.keyForTpi = keyForTpi;
    }

    public static final class EngineResult {
        public final Map<String, Map<String, Transactions>> coreGroups;
        public final Map<String, Map<String, Transactions>> thirdPartyGroups;

        EngineResult(Map<String, Map<String, Transactions>> coreGroups, Map<String, Map<String, Transactions>> thirdPartyGroups) {
            this.coreGroups = coreGroups;
            this.thirdPartyGroups = thirdPartyGroups;
        }
    }

    public EngineResult group(Collection<Transactions> coreCandidates, Collection<Transactions> thirdPartyCandidates, TransactionPairIdentifier primaryTpi, Function<Transactions, String> coreDupKeyFn, Function<Transactions, String> tpDupKeyFn) {
        Operator op = primaryTpi.getOperator();
        boolean hasRegex = primaryTpi.getValue() != null && !primaryTpi.getValue().isBlank() && primaryTpi.getPairGroup() != null;

        return switch (op) {
            case EQUALS , MATCH_REGEX, EMPTY, NOT_EMPTY -> groupByKey(coreCandidates, thirdPartyCandidates, primaryTpi, coreDupKeyFn, tpDupKeyFn);
            case CONTAINS -> hasRegex ? groupByKey(coreCandidates, thirdPartyCandidates, primaryTpi, coreDupKeyFn, tpDupKeyFn) : fuzzyLogic(coreCandidates, thirdPartyCandidates, primaryTpi, coreDupKeyFn, tpDupKeyFn);
            default -> throw new InvalidConfigException("Operator not supported");
        };
    }

    private EngineResult groupByKey(Collection<Transactions> coreCandidates, Collection<Transactions> thirdPartyCandidates, TransactionPairIdentifier tpi, Function<Transactions, String> coreDupKeyFn, Function<Transactions, String> tpDupKeyFn) {
        Map<String, Map<String, Transactions>> coreGroups = new HashMap<>();
        for (Transactions core : coreCandidates) {
            Object raw = fieldAccessor.apply(core, tpi.getSourceColumn());
            String key = keyForTpi.apply(tpi, raw);
            if (key == null) continue;
            coreGroups.computeIfAbsent(key, k -> new LinkedHashMap<>())
                    .put(coreDupKeyFn.apply(core), core);
        }

        Map<String, Map<String, Transactions>> tpGroups = new HashMap<>();
        for (Transactions tp : thirdPartyCandidates) {
            Object raw = fieldAccessor.apply(tp, tpi.getDestinationColumn());
            String key = keyForTpi.apply(tpi, raw);
            if (key == null) continue;
            tpGroups.computeIfAbsent(key, k -> new LinkedHashMap<>())
                    .put(tpDupKeyFn.apply(tp), tp);
        }

        return new EngineResult(coreGroups, tpGroups);
    }

    private EngineResult fuzzyLogic(Collection<Transactions> coreCandidates, Collection<Transactions> thirdPartyCandidates, TransactionPairIdentifier tpi, Function<Transactions, String> coreDupKeyFn, Function<Transactions, String> tpDupKeyFn) {
        Function<Transactions, Object> coreValueFn = c -> fieldAccessor.apply(c, tpi.getSourceColumn());
        Function<Transactions, Object> tpValueFn = t -> fieldAccessor.apply(t, tpi.getDestinationColumn());

        PairFinder pairFinder = PairFinder.build(coreCandidates.stream(), thirdPartyCandidates, coreValueFn, tpValueFn);

        DisjointSet<Transactions> dsu = new DisjointSet<>();
        coreCandidates.forEach(dsu::makeSet);
        thirdPartyCandidates.forEach(dsu::makeSet);

        for (Transactions core : coreCandidates) {
            Object coreValue = coreValueFn.apply(core);
            for (Transactions tp : pairFinder.candidates(core, coreValue)) {
                dsu.union(core, tp);
            }
        }

        Map<Transactions, String> rootToGroupId = new IdentityHashMap<>();
        Map<String, Map<String, Transactions>> coreGroups = new HashMap<>();
        Map<String, Map<String, Transactions>> tpGroups = new HashMap<>();

        for (Transactions core : coreCandidates) {
            String groupId = rootToGroupId.computeIfAbsent(dsu.find(core), r -> "grp_" + rootToGroupId.size());
            coreGroups.computeIfAbsent(groupId, k -> new LinkedHashMap<>()).put(coreDupKeyFn.apply(core), core);
        }
        for (Transactions tp : thirdPartyCandidates) {
            String groupId = rootToGroupId.computeIfAbsent(dsu.find(tp), r -> "grp_" + rootToGroupId.size());
            tpGroups.computeIfAbsent(groupId, k -> new LinkedHashMap<>()).put(tpDupKeyFn.apply(tp), tp);
        }

        return new EngineResult(coreGroups, tpGroups);
    }
}
