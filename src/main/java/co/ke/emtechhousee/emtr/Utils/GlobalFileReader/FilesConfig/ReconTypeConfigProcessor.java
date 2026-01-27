package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig;

import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions.ProductConfigNotFoundException;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.GFRProductConfigRequest;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.rrnbuilder.ReferenceRule;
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

            // 1. Load config from JSON file
//        ProductsConfig config = ProductsConfig.loadFromFile(fileConfigPath);
            ProductsConfig config;

            //TODO update with glMaintenanceId
            if (action.equalsIgnoreCase("Process")){
                config = configurationLoader.loadFromDatabase(glMaintenanceId, mgtType, request.getFileConfigId());
            } else if (action.equalsIgnoreCase("Preview")){
                config = configurationLoader.mapPreviewToProductsConfig(request);
             }else {
                throw new ProductConfigNotFoundException("GFR action not found. Please ensure you're either processing or performing a preview");
            }

            // 2. Find fileType config dynamically
            ProductsConfig.RecontypeConfig recontypeConfig = config.getProducts().get(glMaintenanceId).get(glMaintenanceId);
            ProductsConfig.FileTypeConfig matchedFileTypeConfig = recontypeConfig.getFileTypes().stream()
//                    .filter(ft -> ft.getType().equalsIgnoreCase(fileType))
                    .findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("file config not found. Please check your configuration file and ensure the key exists for GL " + glMaintenanceId));


            // 3. Validate config columns using DynamicColumnMapper (TransactionRecord as source of truth)
            ReconTypeConfigValidator.validateFileTypeColumnsWithMapper(matchedFileTypeConfig.getColumns(), glMaintenanceId, dynamicColumnMapper);

            // 4. Retrieve columns for processing
            Map<String, ProductsConfig.Column> columns = matchedFileTypeConfig.getColumns();

            //Retrieve delimiter, parsing method and skiplines count
            String delimiter = matchedFileTypeConfig.getDelimiter();
            String parsingMethod = matchedFileTypeConfig.getParsingMethod();
            int totalColumns = matchedFileTypeConfig.getTotalColumns();
            int sheetIndex = matchedFileTypeConfig.getSheetIndex();
            String amountFormat = matchedFileTypeConfig.getAmountFormat();
            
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
                        .build())
                    .collect(Collectors.toList());
            }

            // Extract TrantypeFilter configuration
            String trantypeIdentifier = null;
            String trantypeIdentifierValue = null;
            String trantypeColName = null;
            String debitIdentifier = null;
            String creditIdentifier = null;
            
            if (matchedFileTypeConfig.getTrantypeFilter() != null) {
                ProductsConfig.TrantypeFilter trantypeFilter = matchedFileTypeConfig.getTrantypeFilter();
                trantypeIdentifier = trantypeFilter.getTranTypeIdentifier();
                trantypeIdentifierValue = trantypeFilter.getTranTypeIdentifierValue();
                trantypeColName = trantypeFilter.getColName();
                debitIdentifier = trantypeFilter.getDebitIdentifier();
                creditIdentifier = trantypeFilter.getCreditIdentifier();
            }

            // Build ColumnConfig map for flexible parsing (supports both index and position-based)
            Map<String, ColumnConfig> columnConfigs = buildColumnConfigs(columns);

            //Account col
            ProductsConfig.Column glAccountCol = columns.get("glAccount");
            int glAccountIndex = glAccountCol.getIndex() != null ? glAccountCol.getIndex() : -1;

            //Account col
            ProductsConfig.Column accountCol = columns.get("accountNumber");
            int accountIndex = accountCol.getIndex() != null ? accountCol.getIndex() : -1;

            //tranDate
            ProductsConfig.Column transactionDateCol = columns.get("tranDate");
            int dateIndex = transactionDateCol.getIndex() != null ? transactionDateCol.getIndex() : -1;
            String dateFormat = transactionDateCol.getFormat();

            //TranId
            ProductsConfig.Column tranIdCol = columns.get("tranId");
            int tranIdIndex = tranIdCol.getIndex() != null ? tranIdCol.getIndex() : -1;

            //TranType
            ProductsConfig.Column tranTypeCol = columns.get("tranType");
            int tranTypeIndex = tranTypeCol.getIndex() != null ? tranTypeCol.getIndex() : -1;

            //valueDate
            ProductsConfig.Column valueDateCol = columns.get("valueDate");
            int valueDateIndex = valueDateCol.getIndex() != null ? valueDateCol.getIndex() : -1;
            String valueDateFormat = valueDateCol.getFormat();

            //TranAmount
            ProductsConfig.Column tranTAmountCol = columns.get("tranAmount");
            int tranAmountIndex = tranTAmountCol.getIndex() != null ? tranTAmountCol.getIndex() : -1;

            //DebitAmount
            ProductsConfig.Column debitAmountCol = columns.get("debitAmount");
            int debitAmountIndex = debitAmountCol.getIndex() != null ? debitAmountCol.getIndex() : -1;

            //CreditAmount
            ProductsConfig.Column creditAmountCol = columns.get("creditAmount");
            int creditAmountIndex = creditAmountCol.getIndex() != null ? creditAmountCol.getIndex() : -1;

            //TranParticular
            ProductsConfig.Column tranParticularCol = columns.get("tranParticular");
            int tranParticularIndex = tranParticularCol.getIndex() != null ? tranParticularCol.getIndex() : -1;

            //TranParticular
            ProductsConfig.Column tranParticular2Col = columns.get("tranParticular2");
            int tranParticular2Index = tranParticular2Col.getIndex() != null ? tranParticular2Col.getIndex() : -1;
            //channel
            ProductsConfig.Column transactionCurrencyCol = columns.get("transactionCurrency");
            int transactionCurrencyIndex = transactionCurrencyCol.getIndex() != null ? transactionCurrencyCol.getIndex() : -1;

            //channel
            ProductsConfig.Column accountCurrencyCol = columns.get("accountCurrency");
            int accountCurrencyIndex = accountCurrencyCol.getIndex() != null ? accountCurrencyCol.getIndex() : -1;

            //RefNum
            ProductsConfig.Column refNumCol = columns.get("refNum");
            int refNumIndex = refNumCol.getIndex() != null ? refNumCol.getIndex() : -1;

            //tranRemarks
            ProductsConfig.Column tranRemarksCol = columns.get("tranRemarks");
            int tranRemarksIndex = tranRemarksCol.getIndex() != null ? tranRemarksCol.getIndex() : -1;

            //solId
            ProductsConfig.Column solIdCol = columns.get("solId");
            int solIdIndex = solIdCol.getIndex() != null ? solIdCol.getIndex() : -1;

            //rate
            ProductsConfig.Column rateCol = columns.get("rate");
            int rateIndex = rateCol.getIndex() != null ? rateCol.getIndex() : -1;

            //consumerId
            ProductsConfig.Column consumerIdCol = columns.get("consumerId");
            int consumerIdIndex = consumerIdCol.getIndex() != null ? consumerIdCol.getIndex() : -1;

            //invoiceId
            ProductsConfig.Column invoiceIdCol = columns.get("invoiceId");
            int invoiceIdIndex = invoiceIdCol.getIndex() != null ? invoiceIdCol.getIndex() : -1;

            //tranEventCode
            ProductsConfig.Column tranEventCodeCol = columns.get("tranEventCode");
            int tranEventCodeIndex = tranEventCodeCol.getIndex() != null ? tranEventCodeCol.getIndex() : -1;

            //paymentTrackingId
            ProductsConfig.Column paymentTrackingIdCol = columns.get("paymentTrackingId");
            int paymentTrackingIdIndex = paymentTrackingIdCol.getIndex() != null ? paymentTrackingIdCol.getIndex() : -1;

            //channel
            ProductsConfig.Column channelCol = columns.get("channel");
            int channelIndex = channelCol.getIndex() != null ? channelCol.getIndex() : -1;

            //refCurrency
            ProductsConfig.Column refCurrencyCol = columns.get("refCurrency");
            int refCurrencyIndex = refCurrencyCol.getIndex() != null ? refCurrencyCol.getIndex() : -1;

            //branchCode
            ProductsConfig.Column branchCodeCol = columns.get("branchCode");
            int branchCodeIndex = branchCodeCol.getIndex() != null ? branchCodeCol.getIndex() : -1;

            //finResponseCode
            ProductsConfig.Column finResponseCodeCol = columns.get("finResponseCode");
            int finResponseCodeIndex = finResponseCodeCol.getIndex() != null ? finResponseCodeCol.getIndex() : -1;

            //tranStatus
            ProductsConfig.Column tranStatusCol = columns.get("tranStatus");
            int tranStatusIndex = tranStatusCol.getIndex() != null ? tranStatusCol.getIndex() : -1;

            // Map reference pipeline from ProductsConfig to entity model
            co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.rrnbuilder.ReferencePipeline referencePipeline = null;
            if (matchedFileTypeConfig.getReferencePipeline() != null && 
                matchedFileTypeConfig.getReferencePipeline().getRules() != null &&
                !matchedFileTypeConfig.getReferencePipeline().getRules().isEmpty()) {
                referencePipeline = convertToEntityPipeline(matchedFileTypeConfig.getReferencePipeline());
            }

            // Map balance config from ProductsConfig to entity model
            co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.BalanceConfig balanceConfig = null;
            if (matchedFileTypeConfig.getBalanceConfig() != null && matchedFileTypeConfig.getBalanceConfig().getEnabled()) {
                balanceConfig = convertToEntityBalanceConfig(matchedFileTypeConfig.getBalanceConfig());
            }

            return ReconTypeFileInfo.builder()
                    .delimiter(delimiter)
                    .parsingMethod(parsingMethod)
                    .columnConfigs(columnConfigs)
                    
                    // XML configuration
                    .recordPath(recordPath)
                    .namespace(namespace)
                    .useNamespace(useNamespace)

                    // Multi-filter system
                    .lineFilters(lineFilters)

                    .sheetIndex(sheetIndex)
                    .totalColumns(totalColumns)
                    .amountFormat(amountFormat)
                    
                    // Reference pipeline for RRN extraction
                    .referencePipeline(referencePipeline)
                    
                    // Balance configuration for balance extraction
                    .balanceConfig(balanceConfig)
                    
                    // TrantypeFilter configuration
                    .trantypeIdentifier(trantypeIdentifier)
                    .trantypeIdentifierValue(trantypeIdentifierValue)
                    .trantypeColName(trantypeColName)
                    .debitIdentifier(debitIdentifier)
                    .creditIdentifier(creditIdentifier)
                    
                    // Legacy fields for backward compatibility
                    .tranDateIdx(dateIndex)
                    .tranDateFormat(dateFormat)
                    .valueDateIdx(valueDateIndex)
                    .valueDateFormat(valueDateFormat)
                    .accountNumberIdx(accountIndex)
                    .glAccountIdx(glAccountIndex)
                    .tranTypeIdx(tranTypeIndex)
                    .tranAmountIdx(tranAmountIndex)
                    .debitAmountIdx(debitAmountIndex)
                    .creditAmountIdx(creditAmountIndex)
                    .tranIdIdx(tranIdIndex)
                    .tranParticularIdx(tranParticularIndex)
                    .tranParticular2Idx(tranParticular2Index)
                    .transactionCurrencyIdx(transactionCurrencyIndex)
                    .accountCurrencyIdx(accountCurrencyIndex)
                    .refNumIdx(refNumIndex)
                    .tranRemarksIdx(tranRemarksIndex)
                    .rateIdx(rateIndex)
                    .solIdIdx(solIdIndex)
                    .invoiceIdIdx(invoiceIdIndex)
                    .consumerIdIdx(consumerIdIndex)
                    .tranEventCodeIdx(tranEventCodeIndex)
                    .paymentTrackingIdIdx(paymentTrackingIdIndex)
                    .channelIdx(channelIndex)
                    .tranStatusIdx(tranStatusIndex)
                    .finResponseCodeIdx(finResponseCodeIndex)
                    .refCurrencyIdx(refCurrencyIndex)
                    .branchIdx(branchCodeIndex)
                    .build();
        }catch (ProductConfigNotFoundException e){
            e.printStackTrace();
            throw e;
        }
    }
    
    /**
     * Build ColumnConfig map from ProductsConfig.Column map
     * Supports both index-based and position-based configurations
     */
    private Map<String, ColumnConfig> buildColumnConfigs(Map<String, ProductsConfig.Column> columns) {
        Map<String, ColumnConfig> columnConfigs = new HashMap<>();
        
        columns.forEach((fieldName, column) -> {
            ColumnConfig config = ColumnConfig.builder()
                    .colName(fieldName)
                    .index(column.getIndex())
                    .startPosition(column.getStartPosition())
                    .endPosition(column.getEndPosition())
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

    /**
     * Convert ProductsConfig.ReferencePipeline to entity ReferencePipeline
     * This creates a transient entity instance (not persisted) for use in RRN extraction
     */
    private co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.rrnbuilder.ReferencePipeline convertToEntityPipeline(
            ProductsConfig.ReferencePipeline configPipeline) {
        
        if (configPipeline == null || configPipeline.getRules() == null) {
            return null;
        }

        // Create transient pipeline instance
        co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.rrnbuilder.ReferencePipeline entityPipeline = 
            co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.rrnbuilder.ReferencePipeline.builder()
                .globalFallback(configPipeline.getGlobalFallback())
                .rules(new ArrayList<>())
                .build();

        // Convert each rule
        for (ProductsConfig.ReferenceRule configRule : configPipeline.getRules()) {
            co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.rrnbuilder.ReferenceRule entityRule = 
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
        
        ReferenceRule entityRule =  ReferenceRule.builder()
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
                .conditions(new ArrayList<>())
                .build();

        // Convert conditions if present
        if (configRule.getConditions() != null) {
            for (ProductsConfig.RuleCondition configCondition : configRule.getConditions()) {
                co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.rrnbuilder.RuleCondition entityCondition = 
                    convertToEntityCondition(configCondition);
                entityRule.getConditions().add(entityCondition);
            }
        }

        return entityRule;
    }

    /**
     * Convert ProductsConfig.RuleCondition to entity RuleCondition
     */
    private co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.rrnbuilder.RuleCondition convertToEntityCondition(
            ProductsConfig.RuleCondition configCondition) {
        
        return co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.rrnbuilder.RuleCondition.builder()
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
    private co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.BalanceConfig convertToEntityBalanceConfig(
            ProductsConfig.BalanceConfig configBalanceConfig) {
        
        if (configBalanceConfig == null) {
            return null;
        }

        co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.BalanceConfig entityBalanceConfig = 
            co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.BalanceConfig.builder()
                .enabled(configBalanceConfig.getEnabled())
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
    private co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.BalanceRule convertToEntityBalanceRule(
            ProductsConfig.BalanceRule configRule) {
        
        if (configRule == null) {
            return null;
        }

        return co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.BalanceRule.builder()
            .balanceType(configRule.getBalanceType() != null ? 
                co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.BalanceType.valueOf(configRule.getBalanceType().name()) : null)
            .enabled(configRule.getEnabled())
            .extractionMethod(configRule.getExtractionMethod() != null ? 
                co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.BalanceExtractionMethod.valueOf(configRule.getExtractionMethod().name()) : null)
            // Running Balance
            .balanceColumnIndex(configRule.getBalanceColumnIndex())
            // Static value
            .staticColumnIndex(configRule.getStaticColumnIndex())
            .staticRowPosition(configRule.getStaticRowPosition() != null ? 
                co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.StaticRowPosition.valueOf(configRule.getStaticRowPosition().name()) : null)
            .staticRowNumber(configRule.getStaticRowNumber())
            // Row Identifier
            .identifierColumnIndex(configRule.getIdentifierColumnIndex())
            .identifierValue(configRule.getIdentifierValue())
            .identifierMatchType(configRule.getIdentifierMatchType() != null ? 
                co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.IdentifierMatchType.valueOf(configRule.getIdentifierMatchType().name()) : null)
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
            // Common
            .fallbackValue(configRule.getFallbackValue())
            .build();
    }
}
