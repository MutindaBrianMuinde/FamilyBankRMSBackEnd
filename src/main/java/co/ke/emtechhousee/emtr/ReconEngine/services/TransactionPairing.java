package co.ke.emtechhousee.emtr.ReconEngine.services;

import co.ke.emtechhousee.emtr.ReconEngine.dtos.CandidatePairDto;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.MatchingRuleConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.Operator;
import co.ke.emtechhousee.emtr.StandardConfigs.pairidentifier.TransactionPairIdentifier;
import co.ke.emtechhousee.emtr.StandardConfigs.pairidentifier.TransactionPairIdentifierRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.stream.IntStream;

@Service
@RequiredArgsConstructor
@Slf4j
public class TransactionPairing {

    private final TransactionPairIdentifierRepository pairIdentifierRepository;

    private record CompositeKey(List<Object> parts) {
    }


    public List<CandidatePairDto> identifyPairs(List<Transactions> coreTransactions, List<Transactions> tpTransactions,MatchingRuleConfig rule) {

        log.info("Starting pair identification for rule: {}", rule.getMatchingRuleName());
        log.info("Core transactions: {}, TP transactions: {}", coreTransactions.size(), tpTransactions.size());

        List<TransactionPairIdentifier> identifiers = pairIdentifierRepository.findByMatchingRuleConfigOrderByPriorityAsc(rule);

        if (identifiers.isEmpty()) return Collections.emptyList();

        List<TransactionPairIdentifier> eqIds = identifiers.stream()
                .filter(id -> id.getOperator() == Operator.EQUALS)
                .toList();

        List<Map<String, Object>> coreVals = precomputeValues(coreTransactions);
        List<Map<String, Object>> tpVals = precomputeValues(tpTransactions);

        // Build composite index on TP for equality identifiers
        Map<CompositeKey, List<Integer>> tpIndex = new HashMap<>();
        if (!eqIds.isEmpty()) {
            for (int j = 0; j < tpTransactions.size(); j++) {
                Map<String, Object> row = tpVals.get(j);
                List<Object> parts = new ArrayList<>(eqIds.size());
                for (TransactionPairIdentifier id : eqIds) {
                    parts.add(row.get(safeLower(id.getDestinationColumn())));
                }
                CompositeKey key = new CompositeKey(parts);
                tpIndex.computeIfAbsent(key, k -> new ArrayList<>()).add(j);
            }
        }


        Queue<CandidatePairDto> results = new ConcurrentLinkedQueue<>();
        IntStream.range(0, coreTransactions.size()).parallel().forEach(i -> {
            Transactions coreTx = coreTransactions.get(i);
            Map<String, Object> cv = coreVals.get(i);

            List<Integer> candidateIdx;
            if (!eqIds.isEmpty()) {
                List<Object> parts = new ArrayList<>(eqIds.size());
                for (TransactionPairIdentifier id : eqIds) {
                    parts.add(cv.get(safeLower(id.getSourceColumn())));
                }
                CompositeKey ck = new CompositeKey(parts);
                candidateIdx = tpIndex.getOrDefault(ck, Collections.emptyList());
            } else {
                candidateIdx = Collections.emptyList();
            }

            if (candidateIdx.isEmpty()) return;

            for (int tpIndexVal : candidateIdx) {
                Transactions tpTx = tpTransactions.get(tpIndexVal);
                CandidatePairDto pair = evaluateTransactionPair(
                        coreTx,
                        tpTx,
                        identifiers,
                        cv,
                        tpVals.get(tpIndexVal),
                        rule.getMatchingRuleName()
                );
                if (pair != null) {
                    results.add(pair);
                }
            }
        });


        log.info("Identified {} candidate pairs for rule: {}", results.size(), rule.getMatchingRuleName());
        return new ArrayList<>(results);
    }

    private static String safeLower(String s) {
        return s == null ? null : s.toLowerCase();
    }

    private List<Map<String, Object>> precomputeValues(List<Transactions> rows) {
        List<Map<String, Object>> list = new ArrayList<>(rows.size());
        for (Transactions t : rows) {
            Map<String, Object> m = new HashMap<>();
            try {
                m.put("rrn", t.getRrn());
                m.put("tranamount", t.getTranAmount());
                m.put("debitamount", t.getDebitAmount());
                m.put("creditamount", t.getCreditAmount());
                m.put("trantype", t.getTranType());
                m.put("tranid", t.getTranId());
                m.put("trandate", t.getTranDate());
                m.put("valuedate", t.getValueDate());
                m.put("statementaccount", t.getStatementAccount());
                m.put("glaccount", t.getGlAccount());
                m.put("customeraccount", t.getCustomerAccount());
                m.put("phonenumber", t.getPhoneNumber());
                m.put("cardnumber", t.getCardNumber());
                m.put("tranremarks", t.getTranRemarks());
                m.put("columna", t.getColumnA());
                m.put("columnb", t.getColumnB());
                m.put("columnc", t.getColumnC());
                m.put("columnd", t.getColumnD());
                m.put("columne", t.getColumnE());
                m.put("columnf", t.getColumnF());
                m.put("columng", t.getColumnG());
                m.put("columnh", t.getColumnH());
                m.put("columni", t.getColumnI());
                m.put("columnj", t.getColumnJ());
                m.put("columnk", t.getColumnK());
                m.put("columnl", t.getColumnL());
                m.put("columnm", t.getColumnM());
                m.put("columnn", t.getColumnN());
                m.put("columno", t.getColumnO());
                m.put("columnp", t.getColumnP());
                m.put("columnq", t.getColumnQ());
                m.put("columnr", t.getColumnR());
                m.put("columns", t.getColumnS());
                m.put("columnt", t.getColumnT());
                m.put("columnu", t.getColumnU());
                m.put("columnv", t.getColumnV());
                m.put("columnw", t.getColumnW());
                m.put("columnx", t.getColumnX());
                m.put("columny", t.getColumnY());
                m.put("columnz", t.getColumnZ());
            } catch (Exception e) {
                log.warn("Error precomputing values: {}", e.getMessage());
            }
            list.add(m);
        }
        return list;
    }

    private CandidatePairDto evaluateTransactionPair(Transactions coreTx, Transactions tpTx, List<TransactionPairIdentifier> identifiers, Map<String, Object> coreVals, Map<String, Object> tpVals, String matchingRuleName) {

        List<CandidatePairDto.IdentifierResult> results = new ArrayList<>();
        boolean allMatched = true;

        for (TransactionPairIdentifier id : identifiers) {
            Object coreVal = coreVals.get(safeLower(id.getSourceColumn()));
            Object tpVal = tpVals.get(safeLower(id.getDestinationColumn()));
            boolean matched = evaluateOperator(coreVal, tpVal, id.getOperator());
            String reason = buildReasonString(coreVal, tpVal, id, matched);

            results.add(new CandidatePairDto.IdentifierResult(
                    id.getSourceColumn(),
                    id.getDestinationColumn(),
                    id.getOperator(),
                    matched,
                    reason
            ));
            if (!matched) { allMatched = false;}
        }

        if (allMatched) {
            CandidatePairDto pair = new CandidatePairDto();
            pair.setCoreTransaction(coreTx);
            pair.setThirdPartyTransaction(tpTx);
            pair.setMatchingRuleName(matchingRuleName);
            pair.setIdentifierResults(results);
            pair.setPerfectMatch(true);
            return pair;
        }

        return null;
    }


    private boolean evaluateOperator(Object coreVal, Object tpVal, Operator op) {
        if (coreVal == null || tpVal == null) {
            return switch (op) {
                case EQUALS -> coreVal == null && tpVal == null;
                case NOT_EQUALS -> coreVal == null ^ tpVal == null;
                case EMPTY -> tpVal == null || tpVal.toString().trim().isEmpty();
                case NOT_EMPTY -> tpVal != null && !tpVal.toString().trim().isEmpty();
                case NOT_CONTAINS, NOT_MATCH_REGEX -> true;
                case CONTAINS, MATCH_REGEX -> false;
                default -> false;
            };
        }

        String coreStr = coreVal.toString().toLowerCase();
        String tpStr = tpVal.toString().toLowerCase();

        return switch (op) {
            case EQUALS -> Objects.equals(coreVal, tpVal);
            case NOT_EQUALS -> !Objects.equals(coreVal, tpVal);
            case CONTAINS -> tpStr.contains(coreStr);
            case NOT_CONTAINS -> !tpStr.contains(coreStr);
            case EMPTY -> tpStr.trim().isEmpty();
            case NOT_EMPTY -> !tpStr.trim().isEmpty();
            case MATCH_REGEX -> safeRegex(tpStr, coreStr, false);
            case NOT_MATCH_REGEX -> safeRegex(tpStr, coreStr, true);
            default -> false;
        };
    }

    private boolean safeRegex(String tpStr, String pattern, boolean negate) {
        try {
            return negate != tpStr.matches(pattern);
        } catch (Exception e) {
            log.warn("Invalid regex pattern: {}", pattern);
            return negate;
        }
    }

    private String buildReasonString(Object coreVal, Object tpVal, TransactionPairIdentifier id, boolean matched) {
        String coreStr = coreVal != null ? coreVal.toString() : "null";
        String tpStr = tpVal != null ? tpVal.toString() : "null";
        return String.format("%s [%s] %s => %s (%s)",
                id.getSourceColumn(),
                coreStr,
                id.getOperator(),
                tpStr,
                matched ? "MATCHED" : "NOT MATCHED");
    }

}
