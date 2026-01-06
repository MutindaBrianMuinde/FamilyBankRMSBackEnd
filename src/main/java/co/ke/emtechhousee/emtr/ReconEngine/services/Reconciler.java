package co.ke.emtechhousee.emtr.ReconEngine.services;

import co.ke.emtechhousee.emtr.ReconEngine.helperClasses.ReconciliationResult;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.models.MatchingConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.repository.MatchingConfigRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.MatchingRuleConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.Operator;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.pairidentifier.TransactionPairIdentifier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
@Slf4j
public class Reconciler {
    private final ReconciliationEngine reconciliationEngine;
    private final MatchingConfigRepository matchingConfigRepository;

    public ReconciliationResult reconcileTransactions(List<Transactions> coreTransactions, List<Transactions> thirdPartyTransactions, List<MatchingRuleConfig> rules, Date processingDate, ModuleType moduleType) {

        //sort unique against duplicates for both core and tp
        List<Transactions> coreDuplicates = new ArrayList<>();
        Map<String, Transactions> uniqueCoreTransactions = new HashMap<>();

        List<Transactions> thirdPartyDuplicates = new ArrayList<>();
        Map<String, Transactions> uniqueThirdPartyTransactions = new HashMap<>();

        for (Transactions tx : coreTransactions) {
            if (uniqueCoreTransactions.containsKey(tx.getRrn())) {
                Transactions existingTransaction = uniqueCoreTransactions.get(tx.getRrn());
                coreDuplicates.add(tx);
                coreDuplicates.add(existingTransaction);
                uniqueCoreTransactions.remove(tx.getRrn());
            } else {
                uniqueCoreTransactions.put(tx.getRrn(), tx);
            }
        }

        for (Transactions tx : thirdPartyTransactions) {
            if (uniqueThirdPartyTransactions.containsKey(tx.getRrn())) {
                Transactions existingTransaction = uniqueThirdPartyTransactions.get(tx.getRrn());
                thirdPartyDuplicates.add(tx);
                thirdPartyDuplicates.add(existingTransaction);
                uniqueThirdPartyTransactions.remove(tx.getRrn());
            } else {
                uniqueThirdPartyTransactions.put(tx.getRrn(), tx);
            }
        }

        //0. Match spillovers against new transactions data.


        //1. Match unique transactions
        List<Transactions> pairedTransactions = new ArrayList<>();
        MatchingConfig matchingConfig = matchingConfigRepository.findById(moduleType.getId()).orElseThrow(() -> new RuntimeException("No matching rule configured for " + moduleType.getModuleName()));
        List<TransactionPairIdentifier> transactionPairIdentifiers = matchingConfig.getTransactionPairIdentifiers();

        Iterator<Transactions> coreIterator = uniqueCoreTransactions.values().iterator();
        while (coreIterator.hasNext()) {
            Transactions coreTxn = coreIterator.next();
            AtomicBoolean isPaired = new AtomicBoolean(false);

            for (TransactionPairIdentifier tpi : transactionPairIdentifiers) {
                if(isPaired.get()) break;
                Optional<Transactions> matchedThirdParty = uniqueThirdPartyTransactions.values().stream()
                        .filter(thirdPartyTxn -> {
                            Object coreValue = reconciliationEngine.getFieldValue(coreTxn, tpi.getSourceColumn());
                            Object thirdPartyValue = reconciliationEngine.getFieldValue(thirdPartyTxn, tpi.getDestinationColumn());
                            return applyOperator(tpi.getOperator(), coreValue, thirdPartyValue, tpi.getValue(), tpi.getGroup());
                        })
                        .findFirst();

                matchedThirdParty.ifPresent(thirdPartyTxn -> {
                    pairedTransactions.add(coreTxn);
                    pairedTransactions.add(thirdPartyTxn);
                    uniqueThirdPartyTransactions.remove(thirdPartyTxn.getRrn());
                    isPaired.set(true);
                });
            }
        }

        //Handle unmatched unique core and thirdparty later
        List<Transactions> unmatchedCoreTransactions = new ArrayList<>(uniqueCoreTransactions.values());
        List<Transactions> unmatchedThirdPartyTransactions = new ArrayList<>(uniqueThirdPartyTransactions.values());

        ReconciliationResult reconciliationResult = new ReconciliationResult();


    }


    private List<Transactions> pairTransactions(Map<String, Transactions> uniqueCoreTransactions, Map<String, Transactions> uniqueThirdPartyTransactions, ModuleType moduleType) {

        List<Transactions> pairedTransactions = new ArrayList<>();

        MatchingConfig matchingConfig = matchingConfigRepository.findById(moduleType.getId())
                .orElseThrow(() -> new RuntimeException("No matching rule configured for " + moduleType.getModuleName()));

        List<TransactionPairIdentifier> transactionPairIdentifiers = matchingConfig.getTransactionPairIdentifiers();

        Iterator<Transactions> coreIterator = uniqueCoreTransactions.values().iterator();
        while (coreIterator.hasNext()) {
            Transactions coreTxn = coreIterator.next();
            AtomicBoolean isPaired = new AtomicBoolean(false);

            for (TransactionPairIdentifier tpi: transactionPairIdentifiers) {
                if(isPaired.get()) break;

                Optional<Transactions> matchedThirdParty = uniqueThirdPartyTransactions.values().stream()
                        .filter(thirdPartyTxn -> {
                            Object coreValue = reconciliationEngine.getFieldValue(coreTxn, tpi.getSourceColumn());
                            Object thirdPartyValue = reconciliationEngine.getFieldValue(thirdPartyTxn, tpi.getDestinationColumn());
                            return applyOperator(tpi.getOperator(), coreValue, thirdPartyValue, tpi.getValue(), tpi.getGroup());
                        })
                        .findFirst();

                matchedThirdParty.ifPresent(thirdPartyTxn -> {
                    pairedTransactions.add(coreTxn);
                    pairedTransactions.add(thirdPartyTxn);
                    uniqueThirdPartyTransactions.remove(thirdPartyTxn.getRrn());
                    isPaired.set(true);
                });
            }
        }

        return pairedTransactions;
    }

    private boolean applyOperator(Operator operator,Object sourceColumnValue, Object destinationColumnValue, String regex, Integer group){
        return switch (operator) {
            case EQUALS -> Objects.equals(sourceColumnValue, destinationColumnValue);
            case NOT_EQUALS -> !Objects.equals(sourceColumnValue, destinationColumnValue);
            case CONTAINS -> sourceColumnValue != null && sourceColumnValue.toString().contains(regex);
            case NOT_CONTAINS -> sourceColumnValue != null && !sourceColumnValue.toString().contains(regex);
            case EMPTY -> sourceColumnValue == null || sourceColumnValue.toString().isEmpty();
            case NOT_EMPTY -> sourceColumnValue != null && !sourceColumnValue.toString().isEmpty();
            case MATCH_REGEX -> applyRegexGroup(sourceColumnValue.toString(), regex, group);
            case NOT_MATCH_REGEX -> !applyRegexGroup(sourceColumnValue.toString(), regex, group);
            default -> throw new IllegalArgumentException("Unsupported operator: " + operator);
        };
    }

    private boolean applyRegexGroup(String value, String regex, Integer group) {
        if (value == null || regex == null) return false;

        Pattern pattern = Pattern.compile(regex);
        Matcher matcher = pattern.matcher(value);

        if (matcher.matches() && group != null && group <= matcher.groupCount()) {
            return matcher.group(group) != null;
        }

        return false;
    }
}
