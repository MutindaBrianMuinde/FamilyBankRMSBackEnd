package co.ke.emtechhousee.emtr.ReconEngine.services.kba.matching;

import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;


@Component
public class SubsetSumMatcher {

    private static final long CENTS_TOLERANCE = 1;
    private static final int DFS_MAX_NODES = 2_000_000;
    private static final int MAX_POOL_SIZE_FOR_DECOMPOSITION = 400;

    public static class NettedGroup {
        public final List<Transactions> members;

        NettedGroup(List<Transactions> members) {
            this.members = members;
        }
    }

    public static class Result {
        public final List<NettedGroup> groups = new ArrayList<>();
        public final List<Transactions> residualCore = new ArrayList<>();
        public final List<Transactions> residualThirdParty = new ArrayList<>();
    }


    private record Item(Transactions txn, boolean isCore, long signedCents) {
    }

    public Result match(List<Transactions> coreCandidates, List<Transactions> thirdPartyCandidates) {
        Result result = new Result();

        List<Item> items = new ArrayList<>(coreCandidates.size() + thirdPartyCandidates.size());
        for (Transactions t : coreCandidates) items.add(toItem(t, true));
        for (Transactions t : thirdPartyCandidates) items.add(toItem(t, false));

        long total = items.stream().mapToLong(Item::signedCents).sum();
        if (Math.abs(total) <= CENTS_TOLERANCE && items.size() >= 2) {
            result.groups.add(new NettedGroup(items.stream().map(Item::txn).toList()));
            return result;
        }

        if (items.size() <= MAX_POOL_SIZE_FOR_DECOMPOSITION) {
            decompose(items, result);
        } else {
            splitResidual(items, result);
        }

        return result;
    }

    private void decompose(List<Item> items, Result result) {
        List<Item> remaining = new ArrayList<>(items);

        remaining.sort((a, b) -> Long.compare(Math.abs(b.signedCents()), Math.abs(a.signedCents())));

        List<Item> stillUnresolved = new ArrayList<>();
        while (!remaining.isEmpty()) {
            Item anchor = remaining.removeFirst();
            List<Item> pool = new ArrayList<>();
            for (Item it : remaining) {
                if (Math.signum(it.signedCents()) != Math.signum(anchor.signedCents())) {
                    pool.add(it);
                }
            }
            List<Item> subset = dfsFindSubsetSummingTo(-anchor.signedCents(), pool);
            if (subset != null) {
                List<Transactions> groupMembers = new ArrayList<>();
                groupMembers.add(anchor.txn());
                for (Item it : subset) groupMembers.add(it.txn());
                result.groups.add(new NettedGroup(groupMembers));
                remaining.removeAll(subset);
            } else {
                stillUnresolved.add(anchor);
            }
        }

        splitResidual(stillUnresolved, result);
    }

    private void splitResidual(List<Item> items, Result result) {
        for (Item it : items) {
            if (it.isCore()) result.residualCore.add(it.txn());
            else result.residualThirdParty.add(it.txn());
        }
    }

    private List<Item> dfsFindSubsetSummingTo(long target, List<Item> pool) {
        if (target == 0) return null;
        List<Item> sorted = new ArrayList<>(pool);
        sorted.sort((a, b) -> Long.compare(Math.abs(b.signedCents()), Math.abs(a.signedCents())));

        int n = sorted.size();
        long[] suffix = new long[n + 1];
        for (int i = n - 1; i >= 0; i--) {
            suffix[i] = suffix[i + 1] + Math.abs(sorted.get(i).signedCents());
        }

        int[] nodeCount = {0};
        List<Item> chosen = new ArrayList<>();
        return dfs(0, target, sorted, suffix, chosen, nodeCount);
    }

    private List<Item> dfs(int index, long remaining, List<Item> pool, long[] suffix, List<Item> chosen, int[] nodeCount) {
        nodeCount[0]++;
        if (nodeCount[0] > DFS_MAX_NODES) return null;
        if (Math.abs(remaining) <= CENTS_TOLERANCE) return new ArrayList<>(chosen);
        if (index >= pool.size()) return null;
        if (suffix[index] < Math.abs(remaining)) return null;

        Item item = pool.get(index);

        chosen.add(item);
        List<Item> withItem = dfs(index + 1, remaining - item.signedCents(), pool, suffix, chosen, nodeCount);
        chosen.removeLast();
        if (withItem != null) return withItem;

        return dfs(index + 1, remaining, pool, suffix, chosen, nodeCount);
    }

    private Item toItem(Transactions t, boolean isCore) {
        BigDecimal amt = t.getTranAmount() == null ? BigDecimal.ZERO : t.getTranAmount();
        boolean isCredit = t.getTranType() != null && t.getTranType().trim().toUpperCase().startsWith("C");
        long cents = amt.movePointRight(2).longValueExact() * (isCredit ? 1 : -1);
        if (!isCore) cents = -cents;
        return new Item(t, isCore, cents);
    }
}