package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig;

import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions.ProductConfigNotFoundException;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.GFRProductConfigRequest;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.BalanceConfig;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.BalanceRule;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.BalanceExtractionMethod;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.BalanceType;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.IdentifierMatchType;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.StaticRowPosition;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.BalanceSourceType;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.rrnbuilder.ReferencePipeline;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.rrnbuilder.ReferenceRule;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.rrnbuilder.RuleCondition;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.rrnbuilder.enums.ConditionLogic;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.rrnbuilder.enums.ConditionOperator;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.rrnbuilder.enums.RuleType;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.services.ConfigurationLoader;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Slf4j
@Service
public class ReconTypeConfigProcessor {

    private final ConfigurationLoader configurationLoader;
    private final DynamicColumnMapper dynamicColumnMapper;

    public ReconTypeConfigProcessor(ConfigurationLoader configurationLoader, DynamicColumnMapper dynamicColumnMapper) {
        this.configurationLoader = configurationLoader;
        this.dynamicColumnMapper = dynamicColumnMapper;
    }

    public ReconTypeFileInfo globalFileProcessor(Long glMaintenanceId, SourceType sourceType, String mgtType, String action, GFRProductConfigRequest request) {
        try {

            ProductsConfig config;

            //TODO update with glMaintenanceId
            if (action.equalsIgnoreCase("Process")) {
                log.info("GL MAINTENANCE {}", glMaintenanceId);
                log.info("FILE CONFIG ID {}", request.getFileConfigId());
                config = configurationLoader.loadFromDatabase(glMaintenanceId, mgtType, request.getFileConfigId());
            } else if (action.equalsIgnoreCase("Preview")) {
                config = configurationLoader.mapPreviewToProductsConfig(request);
            } else {
                throw new ProductConfigNotFoundException("GFR action not found. Please ensure you're either processing or performing a preview");
            }

            // 2. Find fileType config dynamically
            ProductsConfig.RecontypeConfig recontypeConfig = config.getProducts().get(glMaintenanceId).get(glMaintenanceId);
            ProductsConfig.FileTypeConfig matchedFileTypeConfig = recontypeConfig.getFileTypes().stream()
                    .findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("file config not found. Please check your configuration file and ensure the key exists for GL " + glMaintenanceId));


            // 3. Validate config columns using DynamicColumnMapper (TransactionRecord as source of truth)
            ReconTypeConfigValidator.validateFileTypeColumnsWithMapper(matchedFileTypeConfig.getColumns(), glMaintenanceId, dynamicColumnMapper);

            // 4. Retrieve columns for processing
            Map<String, ProductsConfig.Column> columns = matchedFileTypeConfig.getColumns();

            //Retrieve delimiter, parsing method and skiplines count
            boolean regexDelimiter = "regex".equalsIgnoreCase(matchedFileTypeConfig.getDelimiter());
            String delimiter = regexDelimiter || matchedFileTypeConfig.getDelimiter().equalsIgnoreCase("custom")
                    ? matchedFileTypeConfig.getCustomDelimiter()
                    : matchedFileTypeConfig.getDelimiter();
            String parsingMethod = matchedFileTypeConfig.getParsingMethod();
            int totalColumns = matchedFileTypeConfig.getTotalColumns();
            int sheetIndex = matchedFileTypeConfig.getSheetIndex();
            List<Integer> dataSheetIndexes = matchedFileTypeConfig.getDataSheetIndexes();
            String amountFormat = matchedFileTypeConfig.getAmountFormat();

            // Extract balance sheet index early so it can be set directly on ReconTypeFileInfo
            // (avoids any potential JPA-proxy indirection when reading from BalanceConfig entity)
            Integer balanceSheetIndex = (matchedFileTypeConfig.getBalanceConfig() != null)
                    ? matchedFileTypeConfig.getBalanceConfig().getBalanceSheetIndex()
                    : null;

            // XML parsing configuration
            String recordPath = matchedFileTypeConfig.getRecordPath();
            String namespace = matchedFileTypeConfig.getNamespace();
            Boolean useNamespace = matchedFileTypeConfig.getUseNamespace();

            // Map multi-filter rules
            List<LineFilterRuleInfo> lineFilters = null;
            if (matchedFileTypeConfig.getLineFilter() != null &&
                matchedFileTypeConfig.getLineFilter().getLineFilters() != null &&
                !matchedFileTypeConfig.getLineFilter().getLineFilters().isEmpty()) {
                lineFilters = matchedFileTypeConfig.getLineFilter().getLineFilters().stream()
                        .map(rule -> LineFilterRuleInfo.builder()
                                .id(rule.getId())
                                .type(rule.getType())
                                .value(rule.getValue())
                                .enabled(rule.getEnabled() != null ? rule.getEnabled() : true)
                                .priority(rule.getPriority() != null ? rule.getPriority() : 0)
                                .regexFlags(rule.getRegexFlags())
                                .captureGroup(rule.getCaptureGroup() != null ? rule.getCaptureGroup() : 0)
                                // Advanced fields
                                .applyTo(rule.getApplyTo() != null ? rule.getApplyTo() : "entire_line")
                                .columnIndex(rule.getColumnIndex())
                                .negate(rule.getNegate() != null ? rule.getNegate() : false)
                                .logicOperator(rule.getLogicOperator() != null ? rule.getLogicOperator() : "AND")
                                .groupId(rule.getGroupId())
                                .groupLogic(rule.getGroupLogic())
                                .action(rule.getAction() != null ? rule.getAction() : "INCLUDE")
                                .caseSensitive(rule.getCaseSensitive() != null ? rule.getCaseSensitive() : true)
                                .description(rule.getDescription())
                                .build())
                        .collect(Collectors.toList());
            }

            // Extract TrantypeFilter configuration
            String trantypeIdentifier = null;
            String trantypeIdentifierValue = null;
            String staticTranType = null;
            String trantypeColName = null;
            String debitIdentifier = null;
            String creditIdentifier = null;
            java.util.List<String> debitIdentifiers = new java.util.ArrayList<>();
            java.util.List<String> creditIdentifiers = new java.util.ArrayList<>();
            Boolean hasNegativeAmounts = false;
            String negativeAmountHandling = "ignore";
            String unmatchedTranType = "unknown";
            String debitIdentifierMethod = null;
            String creditIdentifierMethod = null;

            if (matchedFileTypeConfig.getTrantypeFilter() != null) {
                ProductsConfig.TrantypeFilter trantypeFilter = matchedFileTypeConfig.getTrantypeFilter();
                trantypeIdentifier = trantypeFilter.getTranTypeIdentifier();
                trantypeIdentifierValue = trantypeFilter.getTranTypeIdentifierValue();
                staticTranType = trantypeFilter.getStaticTranType();
                trantypeColName = trantypeFilter.getColName();
                debitIdentifier = trantypeFilter.getDebitIdentifier();
                creditIdentifier = trantypeFilter.getCreditIdentifier();
                // Array-based identifiers
                debitIdentifiers = trantypeFilter.getDebitIdentifiers() != null
                        ? trantypeFilter.getDebitIdentifiers() : new java.util.ArrayList<>();
                creditIdentifiers = trantypeFilter.getCreditIdentifiers() != null
                        ? trantypeFilter.getCreditIdentifiers() : new java.util.ArrayList<>();
                // Negative amount handling
                hasNegativeAmounts = trantypeFilter.getHasNegativeAmounts() != null
                        ? trantypeFilter.getHasNegativeAmounts() : false;
                negativeAmountHandling = trantypeFilter.getNegativeAmountHandling() != null
                        ? trantypeFilter.getNegativeAmountHandling() : "ignore";
                // Unmatched transaction type fallback
                unmatchedTranType = trantypeFilter.getUnmatchedTranType() != null
                        ? trantypeFilter.getUnmatchedTranType() : "unknown";
                // Per-side identification methods
                debitIdentifierMethod = trantypeFilter.getDebitIdentifierMethod();
                creditIdentifierMethod = trantypeFilter.getCreditIdentifierMethod();
            }

            Map<String, ColumnConfig> columnConfigs = buildColumnConfigs(columns);

            // Validate that no column index exceeds totalColumns (only for delimited/column-based parsing)
            if ("delimited".equalsIgnoreCase(parsingMethod) && totalColumns > 0) {
                validateColumnIndexBounds(columnConfigs, totalColumns);
            }

            // Map reference pipeline from ProductsConfig to entity model
            ReferencePipeline referencePipeline = null;
            if (matchedFileTypeConfig.getReferencePipeline() != null &&
                matchedFileTypeConfig.getReferencePipeline().getRules() != null &&
                !matchedFileTypeConfig.getReferencePipeline().getRules().isEmpty()) {
                referencePipeline = convertToEntityPipeline(matchedFileTypeConfig.getReferencePipeline());
            }

            // Map balance config from ProductsConfig to entity model
            BalanceConfig balanceConfig = null;
            if (matchedFileTypeConfig.getBalanceConfig() != null && matchedFileTypeConfig.getBalanceConfig().getEnabled()) {
                balanceConfig = convertToEntityBalanceConfig(matchedFileTypeConfig.getBalanceConfig());
            }

            // Map file value bindings to runtime info objects
            List<FileValueBindingInfo> fileValueBindings = null;
            if (matchedFileTypeConfig.getFileValueBindings() != null && !matchedFileTypeConfig.getFileValueBindings().isEmpty()) {
                fileValueBindings = matchedFileTypeConfig.getFileValueBindings().stream()
                        .filter(b -> b.getEnabled() == null || b.getEnabled())
                        .map(b -> FileValueBindingInfo.builder()
                                .targetField(b.getTargetField())
                                .sourceRow(b.getSourceRow())
                                .sourceColIndex(b.getSourceColIndex())
                                .sourceStartPosition(b.getSourceStartPosition())
                                .sourceEndPosition(b.getSourceEndPosition())
                                .regexPattern(b.getRegexPattern())
                                .regexGroup(b.getRegexGroup())
                                .header(b.getHeader())
                                .extractionMode(b.getExtractionMode() != null ? b.getExtractionMode() : "FIXED_POSITION")
                                .identifierColumn(b.getIdentifierColumn())
                                .identifierMatchType(b.getIdentifierMatchType())
                                .identifierValue(b.getIdentifierValue())
                                .valueExtractionType(b.getValueExtractionType())
                                .valueColumn(b.getValueColumn())
                                .scopeMode(b.getScopeMode())
                                .enabled(b.getEnabled())
                                .build())
                        .collect(java.util.stream.Collectors.toList());
            }

            return ReconTypeFileInfo.builder()
                    .delimiter(delimiter)
                    .regexDelimiter(regexDelimiter)
                    .parsingMethod(parsingMethod)
                    .columnConfigs(columnConfigs)

                    // XML configuration
                    .recordPath(recordPath)
                    .namespace(namespace)
                    .useNamespace(useNamespace)

                    // Multi-filter system
                    .lineFilters(lineFilters)

                    .sheetIndex(sheetIndex)
                    .dataSheetIndexes(dataSheetIndexes)
                    .balanceSheetIndex(balanceSheetIndex)
                    .totalColumns(totalColumns)
                    .amountFormat(amountFormat)

                    // AI reading settings — the "ocr" parsing method means every read goes through the AI/OCR model
                    .alwaysUseAiRead((matchedFileTypeConfig.getAlwaysUseAiRead() != null && matchedFileTypeConfig.getAlwaysUseAiRead())
                            || "ocr".equalsIgnoreCase(parsingMethod))
                    .aiReadRules(matchedFileTypeConfig.getAiReadRules())

                    // Reference pipeline for RRN extraction
                    .referencePipeline(referencePipeline)

                    // Amount computation adjustments
                    .amountComputationEnabled(matchedFileTypeConfig.getAmountComputationEnabled() != null ? matchedFileTypeConfig.getAmountComputationEnabled() : false)
                    .amountAdjustments(matchedFileTypeConfig.getAmountAdjustments())

                    // Balance configuration for balance extraction
                    .balanceConfig(balanceConfig)

                    // File-level value bindings
                    .fileValueBindings(fileValueBindings)

                    // TrantypeFilter configuration
                    .trantypeIdentifier(trantypeIdentifier)
                    .trantypeIdentifierValue(trantypeIdentifierValue)
                    .staticTranType(staticTranType)
                    .trantypeColName(trantypeColName)
                    .debitIdentifier(debitIdentifier)
                    .creditIdentifier(creditIdentifier)
                    .debitIdentifiers(debitIdentifiers)
                    .creditIdentifiers(creditIdentifiers)
                    .hasNegativeAmounts(hasNegativeAmounts)
                    .negativeAmountHandling(negativeAmountHandling)
                    .unmatchedTranType(unmatchedTranType)
                    .debitIdentifierMethod(debitIdentifierMethod)
                    .creditIdentifierMethod(creditIdentifierMethod)
                    .build();
        } catch (ProductConfigNotFoundException e) {
            e.printStackTrace();
            throw e;
        }
    }

    private Map<String, ColumnConfig> buildColumnConfigs(Map<String, ProductsConfig.Column> columns) {
        Map<String, ColumnConfig> columnConfigs = new HashMap<>();

        columns.forEach((fieldName, column) -> {
            ColumnConfig config = ColumnConfig.builder()
                    .colName(fieldName)
                    .index(column.getIndex())
                    .startPosition(column.getStartPosition())
                    .endPosition(column.getEndPosition())
                    //column extraction params
                    .advancedType(column.getAdvancedType())
                    .regexPattern(column.getRegexPattern())
                    .regexGroup(column.getRegexGroup())
                    // Bridge extraction fields
                    .bridgeColumnName(column.getBridgeColumnName())
                    .comparisonSourceColumnName(column.getComparisonSourceColumnName())
                    .comparisonBridgeColumnName(column.getComparisonBridgeColumnName())

                    .format(column.getFormat())
                    .type(column.getType())
                    .mandatory(column.isMandatory())
                    // XML fields
                    .xmlPath(column.getXmlPath())
                    .extractionType(column.getExtractionType())
                    .attributeName(column.getAttributeName())
                    .defaultValue(column.getDefaultValue())
                    .build();

            columnConfigs.put(fieldName, config);
        });

        return columnConfigs;
    }

    private void validateColumnIndexBounds(Map<String, ColumnConfig> columnConfigs, int totalColumns) {
        List<String> violations = new ArrayList<>();

        for (Map.Entry<String, ColumnConfig> entry : columnConfigs.entrySet()) {
            String fieldName = entry.getKey();
            ColumnConfig config = entry.getValue();

            if (config.getIndex() != null && config.getIndex() >= 0) {
                if (config.getIndex() >= totalColumns) {
                    violations.add(String.format("'%s' (mapped to column index %d)", fieldName, config.getIndex()));
                }
            }
        }

        if (!violations.isEmpty()) {
            String violationList = String.join(", ", violations);
            throw new co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions.FileReaderException(
                    String.format("Column index out of bounds: %s. The file is configured with %d total columns " +
                            "(valid indexes: 0 to %d). Please update your column mappings to stay within bounds.",
                            violationList, totalColumns, totalColumns - 1));
        }
    }

    private ReferencePipeline convertToEntityPipeline(
            ProductsConfig.ReferencePipeline configPipeline) {

        if (configPipeline == null || configPipeline.getRules() == null) {
            return null;
        }

        // Create transient pipeline instance
        ReferencePipeline entityPipeline = ReferencePipeline.builder()
                .globalFallback(configPipeline.getGlobalFallback())
                .rules(new ArrayList<>())
                .build();

        // Convert each rule
        for (ProductsConfig.ReferenceRule configRule : configPipeline.getRules()) {
            ReferenceRule entityRule =
                    convertToEntityRule(configRule);
            entityPipeline.getRules().add(entityRule);
        }

        return entityPipeline;
    }

    /**
     * Convert ProductsConfig.ReferenceRule to entity ReferenceRule
     */
    private ReferenceRule convertToEntityRule(
            ProductsConfig.ReferenceRule configRule) {

        ReferenceRule entityRule = ReferenceRule.builder()
                .name(configRule.getName())
                .type(RuleType.valueOf(configRule.getType().name()))
                .priorityOrder(configRule.getPriorityOrder())
                .fallbackValue(configRule.getFallbackValue())
                .conditionLogic(ConditionLogic.valueOf(configRule.getConditionLogic().name()))
                .colIndex(configRule.getColIndex())
                .startPosition(configRule.getStartPosition())
                .endPosition(configRule.getEndPosition())
                .xmlPath(configRule.getXmlPath())
                .attributeName(configRule.getAttributeName())
                .xmlPaths(configRule.getXmlPaths())
                .regex(configRule.getRegex())
                .flags(configRule.getFlags())
                .captureGroup(configRule.getCaptureGroup())
                .substrStart(configRule.getSubstrStart())
                .substrLen(configRule.getSubstrLen())
                .trimResult(configRule.getTrimResult())
                .cols(configRule.getCols())
                .valueSeparator(configRule.getValueSeparator())
                .prefix(configRule.getPrefix())
                .suffix(configRule.getSuffix())
                .postProcessSteps(configRule.getPostProcessSteps())
                .conditions(new ArrayList<>())
                .build();

        // Convert conditions if present
        if (configRule.getConditions() != null) {
            for (ProductsConfig.RuleCondition configCondition : configRule.getConditions()) {
                RuleCondition entityCondition = convertToEntityCondition(configCondition);
                entityRule.getConditions().add(entityCondition);
            }
        }

        return entityRule;
    }

    /**
     * Convert ProductsConfig.RuleCondition to entity RuleCondition
     */
    private RuleCondition convertToEntityCondition(
            ProductsConfig.RuleCondition configCondition) {

        return RuleCondition.builder()
                .col(configCondition.getCol())
                .operator(ConditionOperator.valueOf(configCondition.getOperator().name()))
                .value(configCondition.getValue())
                .caseSensitive(configCondition.getCaseSensitive())
                .build();
    }

    /**
     * Convert ProductsConfig.BalanceConfig to entity BalanceConfig
     * This creates a transient entity instance (not persisted) for use in balance extraction
     */
    private BalanceConfig convertToEntityBalanceConfig(
            ProductsConfig.BalanceConfig configBalanceConfig) {

        if (configBalanceConfig == null) {
            return null;
        }

        BalanceConfig entityBalanceConfig = BalanceConfig.builder()
                .enabled(configBalanceConfig.getEnabled())
                .balanceSheetIndex(configBalanceConfig.getBalanceSheetIndex())
                .multiBalanceMode(configBalanceConfig.getMultiBalanceMode() != null ? configBalanceConfig.getMultiBalanceMode() : false)
                .multiBalanceIdentifierCol(configBalanceConfig.getMultiBalanceIdentifierCol())
                .multiBalanceOpeningCol(configBalanceConfig.getMultiBalanceOpeningCol())
                .multiBalanceClosingCol(configBalanceConfig.getMultiBalanceClosingCol())
                .multiBalanceSkipHeaderRows(configBalanceConfig.getMultiBalanceSkipHeaderRows() != null ? configBalanceConfig.getMultiBalanceSkipHeaderRows() : 0)
                .useTransactionFilters(configBalanceConfig.getUseTransactionFilters() != null ? configBalanceConfig.getUseTransactionFilters() : false)
                .build();

        // Convert opening balance rule
        if (configBalanceConfig.getOpeningBalanceRule() != null) {
            entityBalanceConfig.setOpeningBalanceRule(convertToEntityBalanceRule(configBalanceConfig.getOpeningBalanceRule()));
        }

        // Convert closing balance rule
        if (configBalanceConfig.getClosingBalanceRule() != null) {
            entityBalanceConfig.setClosingBalanceRule(convertToEntityBalanceRule(configBalanceConfig.getClosingBalanceRule()));
        }

        return entityBalanceConfig;
    }

    /**
     * Convert ProductsConfig.BalanceRule to entity BalanceRule
     */
    private BalanceRule convertToEntityBalanceRule(
            ProductsConfig.BalanceRule configRule) {

        if (configRule == null) {
            return null;
        }

        BalanceRule balanceRule = BalanceRule.builder()
                .id(configRule.getId())
                .balanceType(configRule.getBalanceType() != null ?
                        BalanceType.valueOf(configRule.getBalanceType().name()) : null)
                .enabled(configRule.getEnabled())
                .sourceType(configRule.getSourceType() != null ? BalanceSourceType.valueOf(configRule.getSourceType()) : null)
                .queryType(configRule.getQueryType())
                .databaseQuery(configRule.getDatabaseQuery())
                .queryParameters(configRule.getQueryParameters())
                .extractionMethod(configRule.getExtractionMethod() != null ?
                        BalanceExtractionMethod.valueOf(configRule.getExtractionMethod().name()) : null)
                // Running Balance
                .balanceColumnIndex(configRule.getBalanceColumnIndex())
                // Static value
                .staticColumnIndex(configRule.getStaticColumnIndex())
                .staticRowPosition(configRule.getStaticRowPosition() != null ?
                        StaticRowPosition.valueOf(configRule.getStaticRowPosition().name()) : null)
                .staticRowNumber(configRule.getStaticRowNumber())
                // Row Identifier
                .identifierColumnIndex(configRule.getIdentifierColumnIndex())
                .identifierValue(configRule.getIdentifierValue())
                .identifierMatchType(configRule.getIdentifierMatchType() != null ?
                        IdentifierMatchType.valueOf(configRule.getIdentifierMatchType().name()) : null)
                .valueColumnIndex(configRule.getValueColumnIndex())
                // Calculation
                .calculationExpression(configRule.getCalculationExpression())
                .calculationColumns(configRule.getCalculationColumns())
                // Regex extraction
                .regexPattern(configRule.getRegexPattern())
                .regexColumnIndex(configRule.getRegexColumnIndex())
                .regexCaptureGroup(configRule.getRegexCaptureGroup())
                .regexFlags(configRule.getRegexFlags())
                // XML extraction
                .xmlRecordPath(configRule.getXmlRecordPath())
                .xmlValuePath(configRule.getXmlValuePath())
                .xmlConditionPath(configRule.getXmlConditionPath())
                .xmlConditionValue(configRule.getXmlConditionValue())
                // Conditional filtering
                .useConditionalFiltering(configRule.getUseConditionalFiltering() != null ? configRule.getUseConditionalFiltering() : false)
                .searchDirection(configRule.getSearchDirection() != null ?
                        co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.SearchDirection.valueOf(configRule.getSearchDirection().name()) : null)
                .conditionLogic(configRule.getConditionLogic() != null ?
                        co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.ConditionLogic.valueOf(configRule.getConditionLogic().name()) : null)
                // Common
                .fallbackValue(configRule.getFallbackValue())
                // Balance Verification fields
                .verifyClosingBalance(configRule.getVerifyClosingBalance() != null ? configRule.getVerifyClosingBalance() : false)
                .verificationWindowSize(configRule.getVerificationWindowSize() != null ? configRule.getVerificationWindowSize() : 10)
                .verificationDebitColIndex(configRule.getVerificationDebitColIndex())
                .verificationCreditColIndex(configRule.getVerificationCreditColIndex())
                .verificationTranTypeColIndex(configRule.getVerificationTranTypeColIndex())
                .verificationAmountColIndex(configRule.getVerificationAmountColIndex())
                .build();

        // Convert conditions
        if (configRule.getConditions() != null && !configRule.getConditions().isEmpty()) {
            java.util.List<co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.BalanceCondition> conditions =
                    configRule.getConditions().stream()
                            .map(configCond -> convertToEntityBalanceCondition(configCond, balanceRule))
                            .collect(java.util.stream.Collectors.toList());
            balanceRule.setConditions(conditions);
        }

        // CALCULATED source: restore embedded calculation config + transaction filters 
        if (configRule.getCalculationConfig() != null) {
            balanceRule.setCalculationConfig(configRule.getCalculationConfig());
        }
        if (configRule.getTransactionFilters() != null && !configRule.getTransactionFilters().isEmpty()) {
            // Re-attach back-reference so the filters belong to the rebuilt rule.
            for (co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.TransactionFilter f
                    : configRule.getTransactionFilters()) {
                f.setBalanceRule(balanceRule);
            }
            balanceRule.setTransactionFilters(configRule.getTransactionFilters());
        }

        return balanceRule;
    }

    /**
     * Convert ProductsConfig.BalanceCondition to entity BalanceCondition
     */
    private co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.BalanceCondition
            convertToEntityBalanceCondition(
            ProductsConfig.BalanceCondition configCondition,
            BalanceRule balanceRule) {

        if (configCondition == null) {
            return null;
        }

        return co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.BalanceCondition.builder()
                .columnIndex(configCondition.getColumnIndex())
                .matchType(configCondition.getMatchType() != null ?
                        co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.ConditionMatchType.valueOf(configCondition.getMatchType().name()) : null)
                .value(configCondition.getValue())
                .regexPattern(configCondition.getRegexPattern())
                .regexFlags(configCondition.getRegexFlags())
                .balanceRule(balanceRule)
                .build();
    }
}
