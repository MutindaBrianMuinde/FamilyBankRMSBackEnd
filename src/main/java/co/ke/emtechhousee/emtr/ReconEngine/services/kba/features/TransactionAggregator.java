package co.ke.emtechhousee.emtr.ReconEngine.services.kba.features;

import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceValidationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Component
public class TransactionAggregator {

    public static class AggregationResult {
        public final List<Transactions> logicalGroups = new ArrayList<>();
        public final Map<Transactions, List<Transactions>> membersOf = new IdentityHashMap<>();
    }

    public AggregationResult aggregate(List<Transactions>transactions) {
        AggregationResult result = new AggregationResult();
        Map<String, List<Transactions>> byRrn = new LinkedHashMap<>();
        List<Transactions> ungrouped = new ArrayList<>();
        for (Transactions t : transactions){
            String ref = t.getRefNum();
            if (ref == null || ref.trim().isEmpty()) {
                ungrouped.add(t);
            } else {
                byRrn.computeIfAbsent(ref.trim(), k -> new ArrayList<>()).add(t);
            }
        }

        for (List<Transactions> group: byRrn.values()) {
            if (group.size() == 1) {
                Transactions only = group.getFirst();
                result.logicalGroups.add(only);
                result.membersOf.put(only, group);
            } else {
                Transactions synthetic = buildSynthetic(group);
                result.logicalGroups.add(synthetic);
                result.membersOf.put(synthetic, group);
            }
        }

        for (Transactions t : ungrouped) {
            result.logicalGroups.add(t);
            result.membersOf.put(t, List.of(t));
        }

        return result;
    }

    private Transactions buildSynthetic(List<Transactions> members) {
        Transactions first = members.getFirst();
        BigDecimal totalAmount = members.stream().map(m -> m.getTranAmount() == null ? BigDecimal.ZERO : m.getTranAmount().abs()).reduce(BigDecimal.ZERO, BigDecimal::add);
        long distinctTypes = members.stream().map(m -> normalizeType(m.getTranType())).distinct().count();
        if (distinctTypes > 1) {
            throw new ResourceValidationException("Data not suitable for prediction matching.");
        }

        Date earliest = members.stream()
                .map(Transactions::getTranDate)
                .filter(Objects::nonNull)
                .min(Date::compareTo)
                .orElse(first.getTranDate());

        String combinedRemarks = members.stream()
                .map(m -> firstNonBlank(m.getTranRemarks(), m.getTranParticular()))
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.joining("; "));

        return Transactions.builder()
                .tranId("GROUP_" + first.getRefNum())
                .refNum(first.getRefNum())
                .branch(first.getBranch())
                .tranType(first.getTranType())
                .tranAmount(totalAmount)
                .tranDate(earliest)
                .valueDate(first.getValueDate())
                .tranRemarks(combinedRemarks)
                .transactionCurrency(first.getTransactionCurrency())
                .accountCurrency(first.getAccountCurrency())
                .customerAccount(firstNonBlankField(members, Transactions::getCustomerAccount))
                .accountNumber(firstNonBlankField(members, Transactions::getAccountNumber))
                .statementAccount(firstNonBlankField(members, Transactions::getStatementAccount))
                .senderAccount(firstNonBlankField(members, Transactions::getSenderAccount))
                .receiverAccount(firstNonBlankField(members, Transactions::getReceiverAccount))
                .glMaintenance(first.getGlMaintenance())
                .moduleType(first.getModuleType())
                .build();
    }

    private String normalizeType(String type) {
        return type == null ? "" : type.trim().toUpperCase();
    }


    private String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.trim().isEmpty()) return v;
        }
        return null;
    }

    private String firstNonBlankField(List<Transactions> members, Function<Transactions, String> getter) {
        for (Transactions t : members) {
            String v = getter.apply(t);
            if (v != null && !v.trim().isEmpty()) return v;
        }
        return null;
    }

}
