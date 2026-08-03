package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.services;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions.InvalidEnumValueException;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.balancebuilder.BalanceConfigRequest;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.balancebuilder.BalanceRuleRequest;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.balancebuilder.BalanceConditionRequest;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.balancebuilder.CalculationConfigRequest;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.balancebuilder.TransactionFilterRequest;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.balancebuilder.QueryConfigRequest;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.BalanceConfig;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.BalanceRule;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.BalanceCondition;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.CalculationConfig;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.TransactionFilter;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.BalanceExtractionMethod;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.BalanceType;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.IdentifierMatchType;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.StaticRowPosition;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.SearchDirection;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.ConditionLogic;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.ConditionMatchType;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.BalanceSourceType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.stream.Collectors;

@Slf4j
@Component
@RequiredArgsConstructor
public class BalanceConfigMapper {

    public BalanceConfig toEntity(BalanceConfigRequest request) {
        if (request == null) {
            return null;
        }

        BalanceConfig entity = BalanceConfig.builder()
                .id(request.getId())
                .enabled(request.getEnabled())
                .balanceSheetIndex(request.getBalanceSheetIndex())
                // Multi-balance mode fields
                .multiBalanceMode(request.getMultiBalanceMode() != null ? request.getMultiBalanceMode() : false)
                .multiBalanceIdentifierCol(request.getMultiBalanceIdentifierCol())
                .multiBalanceOpeningCol(request.getMultiBalanceOpeningCol())
                .multiBalanceClosingCol(request.getMultiBalanceClosingCol())
                .multiBalanceSkipHeaderRows(request.getMultiBalanceSkipHeaderRows() != null ? request.getMultiBalanceSkipHeaderRows() : 0)
                .useTransactionFilters(request.getUseTransactionFilters() != null ? request.getUseTransactionFilters() : false)
                .build();

        if (request.getOpeningBalanceRule() != null) {
            entity.setOpeningBalanceRule(toBalanceRuleEntity(request.getOpeningBalanceRule()));
        }

        if (request.getClosingBalanceRule() != null) {
            entity.setClosingBalanceRule(toBalanceRuleEntity(request.getClosingBalanceRule()));
        }

        return entity;
    }

    private BalanceRule toBalanceRuleEntity(BalanceRuleRequest request) {
        if (request == null) {
            return null;
        }

        BalanceRule rule = BalanceRule.builder()
                .id(request.getId())
                .balanceType(parseBalanceType(String.valueOf(request.getBalanceType())))
                .enabled(request.getEnabled())
                // NEW: Balance Source Type (defaults to FILE_EXTRACTION)
                .sourceType(request.getSourceType() != null ? request.getSourceType() : BalanceSourceType.FILE_EXTRACTION)
                // Extraction method (only for FILE_EXTRACTION source type; null for DATABASE_QUERY/CALCULATED)
                .extractionMethod(request.getExtractionMethod() != null ? 
                        parseExtractionMethod(request.getExtractionMethod().name()) : null)
                // RUNNING_BALANCE
                .balanceColumnIndex(request.getBalanceColumnIndex())
                // STATIC_VALUE
                .staticColumnIndex(request.getStaticColumnIndex())
                .staticRowPosition(request.getStaticRowPosition() != null ? 
                        parseStaticRowPosition(request.getStaticRowPosition().name()) : null)
                .staticRowNumber(request.getStaticRowNumber())
                // ROW_IDENTIFIER
                .identifierColumnIndex(request.getIdentifierColumnIndex())
                .identifierValue(request.getIdentifierValue())
                .identifierMatchType(request.getIdentifierMatchType() != null ? 
                        parseIdentifierMatchType(request.getIdentifierMatchType().name()) : null)
                .valueColumnIndex(request.getValueColumnIndex())
                // CALCULATION
                .calculationExpression(request.getCalculationExpression())
                .calculationColumns(request.getCalculationColumns())
                // REGEX_EXTRACTION
                .regexPattern(request.getRegexPattern())
                .regexFlags(request.getRegexFlags())
                .regexColumnIndex(request.getRegexColumnIndex())
                .regexCaptureGroup(request.getRegexCaptureGroup())
                // XML_EXTRACTION
                .xmlRecordPath(request.getXmlRecordPath())
                .xmlValuePath(request.getXmlValuePath())
                .xmlConditionPath(request.getXmlConditionPath())
                .xmlConditionValue(request.getXmlConditionValue())
                // CONDITIONAL FILTERING
                .useConditionalFiltering(request.getUseConditionalFiltering() != null ? request.getUseConditionalFiltering() : false)
                .searchDirection(request.getSearchDirection())
                .conditionLogic(request.getConditionLogic())
                // NEW: DATABASE_QUERY source fields
                .queryType(request.getQueryType())
                .databaseQuery(request.getDatabaseQuery())
                .queryParameters(request.getQueryParameters())
                // Common
                .fallbackValue(request.getFallbackValue())
                .description(request.getDescription())
                // Balance Verification
                .verifyClosingBalance(request.getVerifyClosingBalance() != null ? request.getVerifyClosingBalance() : false)
                .verificationWindowSize(request.getVerificationWindowSize() != null ? request.getVerificationWindowSize() : 10)
                .verificationDebitColIndex(request.getVerificationDebitColIndex())
                .verificationCreditColIndex(request.getVerificationCreditColIndex())
                .verificationTranTypeColIndex(request.getVerificationTranTypeColIndex())
                .verificationAmountColIndex(request.getVerificationAmountColIndex())
                .build();

        // Map conditions
        if (request.getConditions() != null && !request.getConditions().isEmpty()) {
            List<BalanceCondition> conditions = request.getConditions().stream()
                    .map(condReq -> toBalanceConditionEntity(condReq, rule))
                    .collect(Collectors.toList());
            rule.setConditions(conditions);
        }

        // NEW: Map calculation config (for CALCULATED source type)
        if (request.getCalculationConfig() != null) {
            rule.setCalculationConfig(toCalculationConfigEntity(request.getCalculationConfig()));
        }

        // NEW: Map transaction filters (for CALCULATED source type)
        if (request.getCalculationConfig() != null && 
                request.getCalculationConfig().getTransactionFilters() != null && 
                !request.getCalculationConfig().getTransactionFilters().isEmpty()) {
            List<TransactionFilter> transactionFilters = request.getCalculationConfig().getTransactionFilters().stream()
                    .map(filterReq -> toTransactionFilterEntity(filterReq, rule))
                    .collect(Collectors.toList());
            rule.setTransactionFilters(transactionFilters);
        }

        return rule;
    }

    /**
     * Convert CalculationConfigRequest DTO to CalculationConfig entity
     */
    private CalculationConfig toCalculationConfigEntity(CalculationConfigRequest request) {
        if (request == null) {
            return null;
        }

        // Log the incoming request values for debugging
        log.info("[BalanceConfigMapper] Mapping CalculationConfigRequest:");
        log.info("  - useOpeningBalance: {}", request.getUseOpeningBalance());
        log.info("  - openingBalanceSource: {}", request.getOpeningBalanceSource());
        log.info("  - tranTypeSource: {}", request.getTranTypeSource());
        log.info("  - debitOperation (from request): {}", request.getDebitOperation());
        log.info("  - creditOperation (from request): {}", request.getCreditOperation());
        log.info("  - applyTransactionFiltering: {}", request.getApplyTransactionFiltering());
        log.info("  - filterLogic: {}", request.getFilterLogic());
        log.info("  - includeAllTransactions: {}", request.getIncludeAllTransactions());
        if (request.getOpeningBalanceQuery() != null) {
            log.info("  - openingBalanceQuery.query: {}", request.getOpeningBalanceQuery().getQuery());
            log.info("  - openingBalanceQuery.parameters: {}", request.getOpeningBalanceQuery().getParameters());
        }

        CalculationConfig.CalculationConfigBuilder builder = CalculationConfig.builder()
                .useOpeningBalance(request.getUseOpeningBalance())
                .openingBalanceSource(request.getOpeningBalanceSource())
                .staticOpeningValue(request.getStaticOpeningValue())
                .tranTypeSource(request.getTranTypeSource() != null ? request.getTranTypeSource() : "use_step2_config")
                .customTranTypeConfig(request.getCustomTranTypeConfig())
                .applyTransactionFiltering(request.getApplyTransactionFiltering())
                .filterLogic(request.getFilterLogic())
                .debitOperation(request.getDebitOperation())
                .creditOperation(request.getCreditOperation())
                .includeAllTransactions(request.getIncludeAllTransactions());

        // Handle opening balance query
        if (request.getOpeningBalanceQuery() != null) {
            builder.openingBalanceQuery(request.getOpeningBalanceQuery().getQuery());
            builder.openingBalanceQueryParameters(request.getOpeningBalanceQuery().getParameters());
        }

        CalculationConfig config = builder.build();
        log.info("[BalanceConfigMapper] Built CalculationConfig:");
        log.info("  - debitOperation (in entity): {}", config.getDebitOperation());
        log.info("  - creditOperation (in entity): {}", config.getCreditOperation());

        return config;
    }

    /**
     * Convert TransactionFilterRequest DTO to TransactionFilter entity
     */
    private TransactionFilter toTransactionFilterEntity(TransactionFilterRequest request, BalanceRule rule) {
        if (request == null) {
            return null;
        }

        return TransactionFilter.builder()
                .id(request.getId())
                .type(request.getType())
                .value(request.getValue())
                .applyTo(request.getApplyTo() != null ? request.getApplyTo() : "entire_line")
                .columnIndex(request.getColumnIndex())
                .action(request.getAction() != null ? request.getAction() : "INCLUDE")
                .regexFlags(request.getRegexFlags())
                .captureGroup(request.getCaptureGroup())
                .negate(request.getNegate())
                .priority(request.getPriority())
                .logicOperator(request.getLogicOperator())
                .caseSensitive(request.getCaseSensitive())
                .enabled(request.getEnabled())
                .balanceRule(rule)
                .build();
    }

    private BalanceCondition toBalanceConditionEntity(BalanceConditionRequest request, BalanceRule rule) {
        if (request == null) {
            return null;
        }

        return BalanceCondition.builder()
                .id(request.getId())
                .columnIndex(request.getColumnIndex())
                .matchType(request.getMatchType())
                .value(request.getValue())
                .regexPattern(request.getRegexPattern())
                .regexFlags(request.getRegexFlags())
                .balanceRule(rule)
                .build();
    }

    private BalanceType parseBalanceType(String value) {
        if (value == null) {
            return null;
        }
        try {
            return BalanceType.valueOf(value.toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new InvalidEnumValueException("Invalid balance type: " + value +
                                                ". Valid values: OPENING, CLOSING");
        }
    }

    private BalanceExtractionMethod parseExtractionMethod(String value) {
        if (value == null) {
            return null;
        }
        try {
            return BalanceExtractionMethod.valueOf(value.toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new InvalidEnumValueException("Invalid extraction method: " + value +
                                                ". Valid values: RUNNING_BALANCE, STATIC_VALUE, ROW_IDENTIFIER, CALCULATION, REGEX_EXTRACTION, XML_EXTRACTION");
        }
    }

    private StaticRowPosition parseStaticRowPosition(String value) {
        if (value == null) {
            return null;
        }
        try {
            return StaticRowPosition.valueOf(value.toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new InvalidEnumValueException("Invalid row position: " + value +
                                                ". Valid values: FIRST, LAST, SPECIFIC");
        }
    }

    private IdentifierMatchType parseIdentifierMatchType(String value) {
        if (value == null) {
            return null;
        }
        try {
            return IdentifierMatchType.valueOf(value.toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new InvalidEnumValueException("Invalid match type: " + value +
                                                ". Valid values: EQUALS, CONTAINS, STARTS_WITH, ENDS_WITH, REGEX");
        }
    }
}
