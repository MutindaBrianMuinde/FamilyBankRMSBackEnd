package co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.services;

import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.LogicalOperator;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.MatchCondition;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.MatchConditionOperator;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.models.MatchingRuleConfig;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
@Slf4j
public class ConditionEvaluator {

    public String evaluate(Transactions coreTxn, Transactions thirdPartyTxn, MatchingRuleConfig mrc) {
        List<MatchCondition> activeConditions = mrc.getMatchConditions()
                .stream()
                .filter(c -> Boolean.TRUE.equals(c.getStatus()))
                .sorted(Comparator.comparingInt(MatchCondition::getSequenceOrder))
                .toList();

        if (activeConditions.isEmpty()) return null;

        MatchCondition first = activeConditions.get(0);
        Transactions firstTarget = resolveTarget(coreTxn, thirdPartyTxn, first.getAppliedTo());
        String firstValue = resolveValue(firstTarget, first);
        boolean currentResult = applyCondition(first.getOperator(), firstValue, first.getConditionValue());
        String lastFailureReason = currentResult ? null : buildFailureReason(first, firstValue);

        for (int i = 1; i < activeConditions.size(); i++) {
            MatchCondition condition = activeConditions.get(i);
            Transactions target = resolveTarget(coreTxn, thirdPartyTxn, condition.getAppliedTo());
            String value = resolveValue(target, condition);
            boolean conditionResult = applyCondition(condition.getOperator(), value, condition.getConditionValue());

            if (condition.getLogicalOperator() == null || condition.getLogicalOperator() == LogicalOperator.AND) {
                if (!conditionResult) lastFailureReason = buildFailureReason(condition, value);
                currentResult = currentResult && conditionResult;
            } else {
                if (!conditionResult && !currentResult) lastFailureReason = buildFailureReason(condition, value);
                currentResult = currentResult || conditionResult;
            }
        }

        return currentResult ? null : lastFailureReason;
    }

    private Transactions resolveTarget(Transactions coreTxn, Transactions thirdPartyTxn, SourceType appliedTo) {
        return switch (appliedTo) {
            case SOURCE -> coreTxn;
            case BRIDGE -> null;
            case DESTINATION -> thirdPartyTxn;
            case OTHER -> null;
            case SETTLEMENT -> null;
            case COMMISSION -> null;
            case SUMMARY -> null;
            case TAX_CODES -> null;
            default -> null;
        };
    }

    private String resolveValue(Transactions txn, MatchCondition condition) {
        if (Boolean.TRUE.equals(condition.getApplyToSpecificColumn())) {
            Object val = getFieldValue(txn, condition.getColumnName());
            return val != null ? val.toString().trim() : "";
        } else {
            return buildEntireRowValue(txn);
        }
    }

    private String buildEntireRowValue(Transactions txn) {
        return Arrays.stream(Transactions.class.getDeclaredFields())
                .map(field -> {
                    try {
                        field.setAccessible(true);
                        Object val = field.get(txn);
                        return val != null ? val.toString().trim() : "";
                    } catch (IllegalAccessException e) {
                        return "";
                    }
                })
                .filter(s -> !s.isEmpty())
                .collect(Collectors.joining(" "));
    }

    private boolean applyCondition(MatchConditionOperator operator, String value, String conditionValue) {
        if (value == null) value = "";

        return switch (operator) {
            case STARTS_WITH -> {
                if (conditionValue == null) yield false;
                yield value.startsWith(conditionValue);
            }
            case ENDS_WITH -> {
                if (conditionValue == null) yield false;
                yield value.endsWith(conditionValue);
            }
            case CONTAINS -> {
                if (conditionValue == null) yield false;
                yield value.contains(conditionValue);
            }
            case EQUALS -> {
                yield value.equals(conditionValue);
            }
            case MATCHES_REGEX -> {
                if (conditionValue == null) yield false;
                try {
                    yield Pattern.compile(conditionValue).matcher(value).find();
                } catch (Exception e) {
                    log.warn("Invalid regex in match condition: {}", conditionValue);
                    yield false;
                }
            }
            case IS_EMPTY -> {
                yield value.isBlank();
            }
            case LENGTH_GREATER_THAN -> {
                if (conditionValue == null) yield false;
                try {
                    yield value.length() > Integer.parseInt(conditionValue);
                } catch (NumberFormatException e) {
                    log.warn("Invalid length value in match condition: {}", conditionValue);
                    yield false;
                }
            }
            case LENGTH_LESS_THAN -> {
                if (conditionValue == null) yield false;
                try {
                    yield value.length() < Integer.parseInt(conditionValue);
                } catch (NumberFormatException e) {
                    log.warn("Invalid length value in match condition: {}", conditionValue);
                    yield false;
                }
            }
            case LENGTH_EQUALS -> {
                if (conditionValue == null) yield false;
                try {
                    yield value.length() == Integer.parseInt(conditionValue);
                } catch (NumberFormatException e) {
                    log.warn("Invalid length value in match condition: {}", conditionValue);
                    yield false;
                }
            }
        };
    }

    private String buildFailureReason(MatchCondition condition, String actualValue) {
        String target = Boolean.TRUE.equals(condition.getApplyToSpecificColumn())
                ? "column [" + condition.getColumnName() + "]"
                : "entire row";

        String side = condition.getAppliedTo().name();

        return String.format(
                "MATCH_CONDITION_FAILED | Side: %s | Target: %s | Operator: %s | Expected: %s | Actual: %s",
                side,
                target,
                condition.getOperator().name(),
                condition.getConditionValue(),
                actualValue
        );
    }

    private Object getFieldValue(Transactions txn, String fieldName) {
        var accessor = getFastFieldAccessor(fieldName);
        return accessor != null ? accessor.apply(txn) : null;
    }

    private final ConcurrentHashMap<String, Function<Transactions, Object>> fieldAccessors = new ConcurrentHashMap<>();

    private Function<Transactions, Object> getFastFieldAccessor(String fieldName) {
        String key = fieldName.toLowerCase();
        return fieldAccessors.computeIfAbsent(key, f -> switch (f) {
            case "rrn"               -> Transactions::getRrn;
            case "solid"             -> Transactions::getSolId;
            case "tranamount"        -> Transactions::getTranAmount;
            case "feeamount"         -> Transactions::getFeeAmount;
            case "trantype"          -> Transactions::getTranType;
            case "tranid"            -> Transactions::getTranId;
            case "trandate"          -> Transactions::getTranDate;
            case "valuedate"         -> Transactions::getValueDate;
            case "recondate"         -> Transactions::getReconDate;
            case "matchdate"         -> Transactions::getMatchDate;
            case "tranremarks"       -> Transactions::getTranRemarks;
            case "exceptionreason"   -> Transactions::getExceptionReason;
            case "tranparticular"    -> Transactions::getTranParticular;
            case "source"            -> Transactions::getSource;
            case "statementaccount"  -> Transactions::getStatementAccount;
            case "glaccount"         -> Transactions::getGlAccount;
            case "customeraccount"   -> Transactions::getCustomerAccount;
            case "phonenumber"       -> Transactions::getPhoneNumber;
            case "cardnumber"        -> Transactions::getCardNumber;
            case "status"            -> Transactions::getStatus;
            case "description"       -> Transactions::getDescription;
            case "branch"            -> Transactions::getBranch;
            case "commissionamount"  -> Transactions::getCommissionAmount;
            case "fxamount"          -> Transactions::getFxAmount;
            case "agentcode"         -> Transactions::getAgentCode;
            case "refnum"            -> Transactions::getRefNum;
            case "tranparticular2"   -> Transactions::getTranParticular2;
            case "totalamount"       -> Transactions::getTotalAmount;
            case "refcurrency"       -> Transactions::getRefCurrency;
            case "accountcurrency"   -> Transactions::getAccountCurrency;
            case "transactioncurrency" -> Transactions::getTransactionCurrency;
            case "rate"              -> Transactions::getRate;
            case "channel"           -> Transactions::getChannel;
            case "invoiceid"         -> Transactions::getInvoiceId;
            case "consumerid"        -> Transactions::getConsumerId;
            case "traneventcode"     -> Transactions::getTranEventCode;
            case "paymenttrackingid" -> Transactions::getPaymentTrackingId;
            case "transtatus"        -> Transactions::getTranStatus;

            default -> {
                if (f.startsWith("column")) {
                    yield txn -> {
                        try {
                            Field fld = Transactions.class.getDeclaredField(f);
                            fld.setAccessible(true);
                            return fld.get(txn);
                        } catch (Exception e) {
                            return switch (f.toUpperCase()) {
                                case "COLUMNA" -> txn.getColumnA();
                                case "COLUMNB" -> txn.getColumnB();
                                case "COLUMNC" -> txn.getColumnC();
                                case "COLUMND" -> txn.getColumnD();
                                case "COLUMNE" -> txn.getColumnE();
                                case "COLUMNF" -> txn.getColumnF();
                                case "COLUMNG" -> txn.getColumnG();
                                case "COLUMNH" -> txn.getColumnH();
                                case "COLUMNI" -> txn.getColumnI();
                                case "COLUMNJ" -> txn.getColumnJ();
                                case "COLUMNK" -> txn.getColumnK();
                                case "COLUMNL" -> txn.getColumnL();
                                case "COLUMNM" -> txn.getColumnM();
                                case "COLUMNN" -> txn.getColumnN();
                                case "COLUMNO" -> txn.getColumnO();
                                case "COLUMNP" -> txn.getColumnP();
                                case "COLUMNQ" -> txn.getColumnQ();
                                case "COLUMNR" -> txn.getColumnR();
                                case "COLUMNS" -> txn.getColumnS();
                                case "COLUMNT" -> txn.getColumnT();
                                case "COLUMNU" -> txn.getColumnU();
                                case "COLUMNV" -> txn.getColumnV();
                                case "COLUMNW" -> txn.getColumnW();
                                case "COLUMNX" -> txn.getColumnX();
                                case "COLUMNY" -> txn.getColumnY();
                                case "COLUMNZ" -> txn.getColumnZ();
                                default -> null;
                            };
                        }
                    };
                }
                yield null;
            }
        });
    }
}