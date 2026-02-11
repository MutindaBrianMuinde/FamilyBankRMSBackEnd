package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.services;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions.InvalidEnumValueException;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.balancebuilder.BalanceConfigRequest;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.balancebuilder.BalanceRuleRequest;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.balancebuilder.BalanceConditionRequest;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.BalanceConfig;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.BalanceRule;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.BalanceCondition;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.BalanceExtractionMethod;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.BalanceType;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.IdentifierMatchType;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.StaticRowPosition;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.SearchDirection;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.ConditionLogic;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.ConditionMatchType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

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
                .extractionMethod(parseExtractionMethod(String.valueOf(request.getExtractionMethod())))
                // RUNNING_BALANCE
                .balanceColumnIndex(request.getBalanceColumnIndex())
                // STATIC_VALUE
                .staticColumnIndex(request.getStaticColumnIndex())
                .staticRowPosition(parseStaticRowPosition(String.valueOf(request.getStaticRowPosition())))
                .staticRowNumber(request.getStaticRowNumber())
                // ROW_IDENTIFIER
                .identifierColumnIndex(request.getIdentifierColumnIndex())
                .identifierValue(request.getIdentifierValue())
                .identifierMatchType(parseIdentifierMatchType(String.valueOf(request.getIdentifierMatchType())))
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
                // Common
                .fallbackValue(request.getFallbackValue())
                .description(request.getDescription())
                .build();

        // Map conditions
        if (request.getConditions() != null && !request.getConditions().isEmpty()) {
            List<BalanceCondition> conditions = request.getConditions().stream()
                    .map(condReq -> toBalanceConditionEntity(condReq, rule))
                    .collect(Collectors.toList());
            rule.setConditions(conditions);
        }

        return rule;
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
