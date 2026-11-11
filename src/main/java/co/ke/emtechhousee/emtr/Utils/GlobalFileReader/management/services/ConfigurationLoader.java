package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.services;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig.ProductsConfig;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions.ProductConfigNotFoundException;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.GFRColumnConfigRequest;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.GFRProductConfigRequest;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.balancebuilder.BalanceConditionRequest;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.balancebuilder.BalanceRuleRequest;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.rrnbuilder.ReferenceRuleRequest;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.rrnbuilder.RuleConditionRequest;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.*;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.BalanceCondition;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.repos.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.ObjectUtils;

import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class ConfigurationLoader {
    private final GFRProductConfigRepo productRepository;
    private final GFRReconTypeConfigRepo reconTypeRepository;
    private final GFRFiletypeConfigRepo fileTypeRepository;
    private final GFRFileColumnConfigRepo columnRepository;
    private final GFRTrantypeFilterRepo trantypeFilterRepository;

    @Transactional(readOnly = true)
    public ProductsConfig loadFromDatabase(Long glMaintenanceId, String mgtType, Long configId) {
        try {
            String configName =  String.format("%d~%d%s", glMaintenanceId, configId, mgtType).toUpperCase();
            log.info("Loading product config from database {}", configName);
            Optional<GFRProductConfig> product = productRepository.findByGlMaintenanceIdAndFileConfigId(glMaintenanceId, configId);
            if (product.isEmpty()) {
                log.info("File not found for provessing");
                throw new ProductConfigNotFoundException("Product GFR configurations not found");
            }

            log.info("product config id {}, mgtType {}", glMaintenanceId, mgtType);
            GFRReconTypeConfig gfrReconType = reconTypeRepository.findByGlMaintenanceIdAndFileConfigId(glMaintenanceId, configId)
                    .orElseThrow(() -> new ProductConfigNotFoundException("Recon type GFR configuration not found"));

            GFRFiletypeConfig gfileType = fileTypeRepository.findByGlMaintenanceIdAndFileConfigId(glMaintenanceId, configId)
                    .orElseThrow(() -> new ProductConfigNotFoundException("File type GFR configuration not found"));

            GFRTrantypeFilter trantypeFilter = trantypeFilterRepository.findByFileType(gfileType.getId())
                    .orElseThrow(() -> new ProductConfigNotFoundException("Transaction type filters for GFR configuration not found"));

            return mapToProductsConfig(product.get(), gfrReconType, gfileType, trantypeFilter);
        } catch (Exception e) {
            e.printStackTrace();
            throw new ProductConfigNotFoundException("Product GFR configurations not found");
        }
    }

    private ProductsConfig mapToProductsConfig(GFRProductConfig product,
                                               GFRReconTypeConfig reconType,
                                               GFRFiletypeConfig fileType,
                                               GFRTrantypeFilter trantypeFilter
    ) {
        ProductsConfig config = new ProductsConfig();
        Map<Long, Map<Long, ProductsConfig.RecontypeConfig>> productsMap = new HashMap<>();

        // Create RecontypeConfig
        ProductsConfig.RecontypeConfig recontypeConfig = new ProductsConfig.RecontypeConfig();

        // Create FileTypeConfig
        ProductsConfig.FileTypeConfig fileTypeConfig = new ProductsConfig.FileTypeConfig();
        fileTypeConfig.setGlMaintenanceId(fileType.getGlMaintenanceId());
        fileTypeConfig.setFileConfigId(reconType.getFileConfigId());
        fileTypeConfig.setSheetIndex(fileType.getSheetIndex());
        // Parse comma-separated dataSheetIndexes into a List<Integer>; fall back to sheetIndex if absent
        if (fileType.getDataSheetIndexes() != null && !fileType.getDataSheetIndexes().isBlank()) {
            List<Integer> sheetList = Arrays.stream(fileType.getDataSheetIndexes().split(","))
                    .map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .map(Integer::parseInt)
                    .collect(java.util.stream.Collectors.toList());
            fileTypeConfig.setDataSheetIndexes(sheetList);
        } else {
            fileTypeConfig.setDataSheetIndexes(List.of(fileType.getSheetIndex() != null ? fileType.getSheetIndex() : 0));
        }
        fileTypeConfig.setTotalColumns(fileType.getTotalColumns());
        fileTypeConfig.setCustomDelimiter(fileType.getCustomDelimiter());
        fileTypeConfig.setDelimiter(fileType.getDelimiter().equalsIgnoreCase("custom") ? fileType.getCustomDelimiter() : fileType.getDelimiter());
        fileTypeConfig.setParsingMethod(fileType.getParsingMethod());
        fileTypeConfig.setAmountFormat(fileType.getAmountFormat());
        // AI reading settings
        fileTypeConfig.setAlwaysUseAiRead(fileType.getAlwaysUseAiRead());
        fileTypeConfig.setAiParsingSuggestion(fileType.getAiParsingSuggestion());
        fileTypeConfig.setAiParsingSuggestionReason(fileType.getAiParsingSuggestionReason());
        fileTypeConfig.setAiReadRules(fileType.getAiReadRules());
        // XML fields
        fileTypeConfig.setRecordPath(fileType.getRecordPath());
        fileTypeConfig.setNamespace(fileType.getNamespace());
        fileTypeConfig.setUseNamespace(fileType.getUseNamespace());

        // Map line filter rules
        ProductsConfig.LineFilter lineFilterConfig = new ProductsConfig.LineFilter();
        if (fileType.getLineFilters() != null && !fileType.getLineFilters().isEmpty()) {
            List<ProductsConfig.LineFilterRule> rules = fileType.getLineFilters().stream()
                    .map(rule -> {
                        ProductsConfig.LineFilterRule ruleConfig = new ProductsConfig.LineFilterRule();
                        ruleConfig.setId(rule.getId());
                        ruleConfig.setType(rule.getType());
                        ruleConfig.setValue(rule.getValue());
                        ruleConfig.setEnabled(rule.getEnabled());
                        ruleConfig.setPriority(rule.getPriority());
                        ruleConfig.setRegexFlags(rule.getRegexFlags());
                        ruleConfig.setCaptureGroup(rule.getCaptureGroup());
                        // Advanced fields
                        ruleConfig.setApplyTo(rule.getApplyTo() != null ? rule.getApplyTo() : "entire_line");
                        ruleConfig.setColumnIndex(rule.getColumnIndex());
                        ruleConfig.setNegate(rule.getNegate() != null ? rule.getNegate() : false);
                        ruleConfig.setLogicOperator(rule.getLogicOperator() != null ? rule.getLogicOperator() : "AND");
                        ruleConfig.setGroupId(rule.getGroupId());
                        ruleConfig.setGroupLogic(rule.getGroupLogic());
                        ruleConfig.setAction(rule.getAction() != null ? rule.getAction() : "INCLUDE");
                        ruleConfig.setCaseSensitive(rule.getCaseSensitive() != null ? rule.getCaseSensitive() : true);
                        ruleConfig.setDescription(rule.getDescription());
                        return ruleConfig;
                    })
                    .toList();
            lineFilterConfig.setLineFilters(rules);
        }

        // setup trantype filters
        ProductsConfig.TrantypeFilter trantypeFilterConfig = new ProductsConfig.TrantypeFilter();
        trantypeFilterConfig.setTranTypeIdentifier(trantypeFilter.getTranTypeIdentifier());
        trantypeFilterConfig.setTranTypeIdentifierValue(trantypeFilter.getTranTypeIdentifierValue());
        trantypeFilterConfig.setStaticTranType(trantypeFilter.getStaticTranType());
        trantypeFilterConfig.setColName(trantypeFilter.getColName());
        trantypeFilterConfig.setDebitIdentifier(trantypeFilter.getDebitIdentifier());
        trantypeFilterConfig.setCreditIdentifier(trantypeFilter.getCreditIdentifier());
        // Array-based identifiers
        trantypeFilterConfig.setDebitIdentifiers(trantypeFilter.getDebitIdentifiers() != null
                ? trantypeFilter.getDebitIdentifiers() : new java.util.ArrayList<>());
        trantypeFilterConfig.setCreditIdentifiers(trantypeFilter.getCreditIdentifiers() != null
                ? trantypeFilter.getCreditIdentifiers() : new java.util.ArrayList<>());
        // Negative amount handling
        trantypeFilterConfig.setHasNegativeAmounts(trantypeFilter.getHasNegativeAmounts() != null
                ? trantypeFilter.getHasNegativeAmounts() : false);
        trantypeFilterConfig.setNegativeAmountHandling(trantypeFilter.getNegativeAmountHandling() != null
                ? trantypeFilter.getNegativeAmountHandling() : "ignore");
        // Unmatched transaction type fallback
        trantypeFilterConfig.setUnmatchedTranType(trantypeFilter.getUnmatchedTranType() != null
                ? trantypeFilter.getUnmatchedTranType() : "unknown");
        // Per-side identification methods
        trantypeFilterConfig.setDebitIdentifierMethod(trantypeFilter.getDebitIdentifierMethod());
        trantypeFilterConfig.setCreditIdentifierMethod(trantypeFilter.getCreditIdentifierMethod());

        fileTypeConfig.setLineFilter(lineFilterConfig);
        fileTypeConfig.setTrantypeFilter(trantypeFilterConfig);

        // Map columns
        Map<String, ProductsConfig.Column> columnsMap = new HashMap<>();
        for (GFRFileColumnConfig columnEntity : fileType.getColumns()) {
            ProductsConfig.Column column = new ProductsConfig.Column();
            column.setColName(columnEntity.getColName());
            column.setIndex(columnEntity.getColIndex());
            column.setHeader(columnEntity.getHeader());
            column.setFormat(columnEntity.getFormat());
            column.setType(columnEntity.getType());
            column.setMandatory(columnEntity.getMandatory() != null ? columnEntity.getMandatory() : true);
            column.setStartPosition(columnEntity.getStartPosition());
            column.setEndPosition(columnEntity.getEndPosition());
            // Column extraction params
            column.setAdvancedType(columnEntity.getAdvancedType());
            column.setRegexPattern(columnEntity.getRegexPattern());
            column.setRegexGroup(columnEntity.getRegexGroup());
            // Bridge extraction fields
            column.setBridgeColumnName(columnEntity.getBridgeColumnName());
            column.setComparisonSourceColumnName(columnEntity.getComparisonSourceColumnName());
            column.setComparisonBridgeColumnName(columnEntity.getComparisonBridgeColumnName());
            // XML fields
            column.setXmlPath(columnEntity.getXmlPath());
            column.setExtractionType(columnEntity.getExtractionType());
            column.setAttributeName(columnEntity.getAttributeName());
            column.setDefaultValue(columnEntity.getDefaultValue());
            columnsMap.put(columnEntity.getColName(), column);
        }
        fileTypeConfig.setColumns(columnsMap);

        // Map file value bindings from database
        if (fileType.getFileValueBindings() != null && !fileType.getFileValueBindings().isEmpty()) {
            List<ProductsConfig.FileValueBinding> bindings = fileType.getFileValueBindings().stream()
                    .filter(b -> b.getEnabled() == null || b.getEnabled())
                    .map(b -> {
                        ProductsConfig.FileValueBinding binding = new ProductsConfig.FileValueBinding();
                        binding.setId(b.getId());
                        binding.setTargetField(b.getTargetField());
                        binding.setSourceRow(b.getSourceRow());
                        binding.setSourceColIndex(b.getSourceColIndex());
                        binding.setSourceStartPosition(b.getSourceStartPosition());
                        binding.setSourceEndPosition(b.getSourceEndPosition());
                        binding.setRegexPattern(b.getRegexPattern());
                        binding.setRegexGroup(b.getRegexGroup());
                        binding.setHeader(b.getHeader());
                        binding.setExtractionMode(b.getExtractionMode() != null ? b.getExtractionMode() : "FIXED_POSITION");
                        binding.setIdentifierColumn(b.getIdentifierColumn());
                        binding.setIdentifierMatchType(b.getIdentifierMatchType());
                        binding.setIdentifierValue(b.getIdentifierValue());
                        binding.setValueExtractionType(b.getValueExtractionType());
                        binding.setValueColumn(b.getValueColumn());
                        binding.setScopeMode(b.getScopeMode());
                        binding.setEnabled(b.getEnabled());
                        return binding;
                    }).collect(java.util.stream.Collectors.toList());
            fileTypeConfig.setFileValueBindings(bindings);
        }

        // Map amount adjustments from database entity
        if (fileType.getAmountComputationEnabled() != null && fileType.getAmountComputationEnabled()) {
            fileTypeConfig.setAmountComputationEnabled(true);
            if (fileType.getAmountAdjustments() != null && !fileType.getAmountAdjustments().isEmpty()) {
                List<ProductsConfig.AmountAdjustmentConfig> adjustments = fileType.getAmountAdjustments().stream()
                        .map(adj -> {
                            ProductsConfig.AmountAdjustmentConfig adjConfig = new ProductsConfig.AmountAdjustmentConfig();
                            adjConfig.setId(adj.getId());
                            adjConfig.setColumnIndex(adj.getColumnIndex());
                            adjConfig.setOperation(adj.getOperation());
                            adjConfig.setLabel(adj.getLabel());
                            adjConfig.setEnabled(adj.getEnabled() != null ? adj.getEnabled() : true);
                            adjConfig.setPriority(adj.getPriority() != null ? adj.getPriority() : 0);
                            return adjConfig;
                        }).collect(java.util.stream.Collectors.toList());
                fileTypeConfig.setAmountAdjustments(adjustments);
            }
        }

        // Map RRN Reference Pipeline from database entity
        if (!ObjectUtils.isEmpty(fileType.getReferencePipeline())) {
            ProductsConfig.ReferencePipeline referencePipeline = new ProductsConfig.ReferencePipeline();
            referencePipeline.setGlobalFallback(fileType.getReferencePipeline().getGlobalFallback());

            if (!ObjectUtils.isEmpty(fileType.getReferencePipeline().getRules())) {
                referencePipeline.setRules(mapEntityRulesToProductConfigRules(fileType.getReferencePipeline().getRules()));
            }

            fileTypeConfig.setReferencePipeline(referencePipeline);
        }

        // Map Balance Config from database entity
        if (!ObjectUtils.isEmpty(fileType.getBalanceConfig())) {
            ProductsConfig.BalanceConfig balanceConfig = new ProductsConfig.BalanceConfig();
            balanceConfig.setEnabled(fileType.getBalanceConfig().getEnabled());
            balanceConfig.setBalanceSheetIndex(fileType.getBalanceConfig().getBalanceSheetIndex());
            balanceConfig.setMultiBalanceMode(fileType.getBalanceConfig().getMultiBalanceMode());
            balanceConfig.setMultiBalanceIdentifierCol(fileType.getBalanceConfig().getMultiBalanceIdentifierCol());
            balanceConfig.setMultiBalanceOpeningCol(fileType.getBalanceConfig().getMultiBalanceOpeningCol());
            balanceConfig.setMultiBalanceClosingCol(fileType.getBalanceConfig().getMultiBalanceClosingCol());
            balanceConfig.setMultiBalanceSkipHeaderRows(fileType.getBalanceConfig().getMultiBalanceSkipHeaderRows());
            balanceConfig.setUseTransactionFilters(fileType.getBalanceConfig().getUseTransactionFilters() != null ? fileType.getBalanceConfig().getUseTransactionFilters() : false);

            if (!ObjectUtils.isEmpty(fileType.getBalanceConfig().getOpeningBalanceRule())) {
                balanceConfig.setOpeningBalanceRule(mapEntityBalanceRuleToProductConfigBalanceRule(
                        fileType.getBalanceConfig().getOpeningBalanceRule()));
            }

            if (!ObjectUtils.isEmpty(fileType.getBalanceConfig().getClosingBalanceRule())) {
                balanceConfig.setClosingBalanceRule(mapEntityBalanceRuleToProductConfigBalanceRule(
                        fileType.getBalanceConfig().getClosingBalanceRule()));
            }

            fileTypeConfig.setBalanceConfig(balanceConfig);
        }

        // Set file types
        recontypeConfig.setFileTypes(List.of(fileTypeConfig));

        // Build the nested map structure
        Map<Long, ProductsConfig.RecontypeConfig> recontypeMap = new HashMap<>();
        recontypeMap.put(reconType.getGlMaintenanceId(), recontypeConfig);
        productsMap.put(product.getGlMaintenanceId(), recontypeMap);

        config.setProducts(productsMap);
        return config;
    }

    public ProductsConfig mapPreviewToProductsConfig(GFRProductConfigRequest request) {
        ProductsConfig config = new ProductsConfig();

        // FileTypeConfig
        ProductsConfig.FileTypeConfig fileTypeConfig = new ProductsConfig.FileTypeConfig();
        fileTypeConfig.setGlMaintenanceId(request.getGlMaintenanceId());
        fileTypeConfig.setCustomDelimiter(request.getCustomDelimiter());
        fileTypeConfig.setDelimiter(request.getDelimiter().equalsIgnoreCase("custom") ? request.getCustomDelimiter() : request.getDelimiter());
        fileTypeConfig.setParsingMethod(request.getParsingMethod());
        fileTypeConfig.setAmountFormat(request.getAmountFormat());
        fileTypeConfig.setTotalColumns(request.getTotalColumns());
        // Sheet index and multi-sheet data configuration
        fileTypeConfig.setSheetIndex(request.getSheetIndex());
        fileTypeConfig.setDataSheetIndexes(request.getDataSheetIndexes());
        // XML fields
        fileTypeConfig.setRecordPath(request.getRecordPath());
        fileTypeConfig.setNamespace(request.getNamespace());
        fileTypeConfig.setUseNamespace(request.getUseNamespace());
        fileTypeConfig.setAlwaysUseAiRead(request.getAlwaysUseAiRead());
        fileTypeConfig.setAiParsingSuggestion(request.getAiParsingSuggestion());
        fileTypeConfig.setAiParsingSuggestionReason(request.getAiParsingSuggestionReason());
        fileTypeConfig.setAiReadRules(request.getAiReadRules());

        // Map line filter rules
        ProductsConfig.LineFilter lineFilter = new ProductsConfig.LineFilter();
        if (request.getLineFilters() != null && !request.getLineFilters().isEmpty()) {
            List<ProductsConfig.LineFilterRule> rules = request.getLineFilters().stream()
                    .map(ruleReq -> {
                        ProductsConfig.LineFilterRule ruleConfig = new ProductsConfig.LineFilterRule();
                        ruleConfig.setId(ruleReq.getId());
                        ruleConfig.setType(ruleReq.getType());
                        ruleConfig.setValue(ruleReq.getValue());
                        ruleConfig.setEnabled(ruleReq.getEnabled() != null ? ruleReq.getEnabled() : true);
                        ruleConfig.setPriority(ruleReq.getPriority() != null ? ruleReq.getPriority() : 0);
                        ruleConfig.setRegexFlags(ruleReq.getRegexFlags());
                        ruleConfig.setCaptureGroup(ruleReq.getCaptureGroup() != null ? ruleReq.getCaptureGroup() : 0);
                        // Advanced fields
                        ruleConfig.setApplyTo(ruleReq.getApplyTo() != null ? ruleReq.getApplyTo() : "entire_line");
                        ruleConfig.setColumnIndex(ruleReq.getColumnIndex());
                        ruleConfig.setNegate(ruleReq.getNegate() != null ? ruleReq.getNegate() : false);
                        ruleConfig.setLogicOperator(ruleReq.getLogicOperator() != null ? ruleReq.getLogicOperator() : "AND");
                        ruleConfig.setGroupId(ruleReq.getGroupId());
                        ruleConfig.setGroupLogic(ruleReq.getGroupLogic());
                        ruleConfig.setAction(ruleReq.getAction() != null ? ruleReq.getAction() : "INCLUDE");
                        ruleConfig.setCaseSensitive(ruleReq.getCaseSensitive() != null ? ruleReq.getCaseSensitive() : true);
                        ruleConfig.setDescription(ruleReq.getDescription());
                        return ruleConfig;
                    })
                    .toList();
            lineFilter.setLineFilters(rules);
        }

        // setup trantype filters
        ProductsConfig.TrantypeFilter trantypeFilter = new ProductsConfig.TrantypeFilter();
        trantypeFilter.setTranTypeIdentifier(request.getTrantypeFilter().getTranTypeIdentifier());
        trantypeFilter.setTranTypeIdentifierValue(request.getTrantypeFilter().getTranTypeIdentifierValue());
        trantypeFilter.setStaticTranType(request.getTrantypeFilter().getStaticTranType());
        trantypeFilter.setColName(request.getTrantypeFilter().getColName());
        trantypeFilter.setDebitIdentifier(request.getTrantypeFilter().getDebitIdentifier());
        trantypeFilter.setCreditIdentifier(request.getTrantypeFilter().getCreditIdentifier());
        // Array-based identifiers
        trantypeFilter.setDebitIdentifiers(request.getTrantypeFilter().getDebitIdentifiers() != null
                ? request.getTrantypeFilter().getDebitIdentifiers() : new java.util.ArrayList<>());
        trantypeFilter.setCreditIdentifiers(request.getTrantypeFilter().getCreditIdentifiers() != null
                ? request.getTrantypeFilter().getCreditIdentifiers() : new java.util.ArrayList<>());
        // Negative amount handling
        trantypeFilter.setHasNegativeAmounts(request.getTrantypeFilter().getHasNegativeAmounts() != null
                ? request.getTrantypeFilter().getHasNegativeAmounts() : false);
        trantypeFilter.setNegativeAmountHandling(request.getTrantypeFilter().getNegativeAmountHandling() != null
                ? request.getTrantypeFilter().getNegativeAmountHandling() : "ignore");
        // Unmatched transaction type fallback
        trantypeFilter.setUnmatchedTranType(request.getTrantypeFilter().getUnmatchedTranType() != null
                ? request.getTrantypeFilter().getUnmatchedTranType() : "unknown");
        // Per-side identification methods
        trantypeFilter.setDebitIdentifierMethod(request.getTrantypeFilter().getDebitIdentifierMethod());
        trantypeFilter.setCreditIdentifierMethod(request.getTrantypeFilter().getCreditIdentifierMethod());

        fileTypeConfig.setLineFilter(lineFilter);
        fileTypeConfig.setTrantypeFilter(trantypeFilter);

        // Map amount adjustments from request
        if (request.getAmountComputationEnabled() != null && request.getAmountComputationEnabled()) {
            fileTypeConfig.setAmountComputationEnabled(true);
            if (request.getAmountAdjustments() != null && !request.getAmountAdjustments().isEmpty()) {
                List<ProductsConfig.AmountAdjustmentConfig> adjustments = request.getAmountAdjustments().stream()
                        .map(adj -> {
                            ProductsConfig.AmountAdjustmentConfig adjConfig = new ProductsConfig.AmountAdjustmentConfig();
                            adjConfig.setId(adj.getId());
                            adjConfig.setColumnIndex(adj.getColumnIndex());
                            adjConfig.setOperation(adj.getOperation());
                            adjConfig.setLabel(adj.getLabel());
                            adjConfig.setEnabled(adj.getEnabled() != null ? adj.getEnabled() : true);
                            adjConfig.setPriority(adj.getPriority() != null ? adj.getPriority() : 0);
                            return adjConfig;
                        }).collect(java.util.stream.Collectors.toList());
                fileTypeConfig.setAmountAdjustments(adjustments);
            }
        }

        // Setup RRN reference pipeline configuration
        ProductsConfig.ReferencePipeline referencePipeline = new ProductsConfig.ReferencePipeline();
        if (!ObjectUtils.isEmpty(request.getReferencePipeline()) && !ObjectUtils.isEmpty(request.getReferencePipeline().getRules())) {
            referencePipeline.setRules(mapReferenceRules(request.getReferencePipeline().getRules()));
            fileTypeConfig.setReferencePipeline(referencePipeline);
        }

        // Setup balance extraction configuration
        if (!ObjectUtils.isEmpty(request.getBalanceConfig())) {
            ProductsConfig.BalanceConfig balanceConfig = new ProductsConfig.BalanceConfig();
            balanceConfig.setEnabled(request.getBalanceConfig().getEnabled());
            balanceConfig.setBalanceSheetIndex(request.getBalanceConfig().getBalanceSheetIndex());
            balanceConfig.setMultiBalanceMode(request.getBalanceConfig().getMultiBalanceMode());
            balanceConfig.setMultiBalanceIdentifierCol(request.getBalanceConfig().getMultiBalanceIdentifierCol());
            balanceConfig.setMultiBalanceOpeningCol(request.getBalanceConfig().getMultiBalanceOpeningCol());
            balanceConfig.setMultiBalanceClosingCol(request.getBalanceConfig().getMultiBalanceClosingCol());
            balanceConfig.setMultiBalanceSkipHeaderRows(request.getBalanceConfig().getMultiBalanceSkipHeaderRows());
            balanceConfig.setUseTransactionFilters(request.getBalanceConfig().getUseTransactionFilters() != null ? request.getBalanceConfig().getUseTransactionFilters() : false);

            if (!ObjectUtils.isEmpty(request.getBalanceConfig().getOpeningBalanceRule())) {
                balanceConfig.setOpeningBalanceRule(mapBalanceRules(request.getBalanceConfig().getOpeningBalanceRule()));
            }

            if (!ObjectUtils.isEmpty(request.getBalanceConfig().getClosingBalanceRule())) {
                balanceConfig.setClosingBalanceRule(mapBalanceRules(request.getBalanceConfig().getClosingBalanceRule()));
            }

            fileTypeConfig.setBalanceConfig(balanceConfig);
        }

        // Convert the cols List 2 Map
        Map<String, ProductsConfig.Column> columnMap = new HashMap<>();
        for (GFRColumnConfigRequest col : request.getColumns()) {
            ProductsConfig.Column column = new ProductsConfig.Column();
            column.setColName(col.getColName());
            column.setIndex(col.getColIndex());
            column.setFormat(col.getFormat());
            column.setHeader(col.getHeader());
            column.setType(col.getType());
            column.setMandatory(col.getMandatory());
            column.setStartPosition(col.getStartPosition());
            column.setEndPosition(col.getEndPosition());
            //column extraction params
            column.setAdvancedType(col.getAdvancedType());
            column.setRegexPattern(col.getRegexPattern());
            column.setRegexGroup(col.getRegexGroup());
            // Bridge extraction fields
            column.setBridgeColumnName(col.getBridgeColumnName());
            column.setComparisonSourceColumnName(col.getComparisonSourceColumnName());
            column.setComparisonBridgeColumnName(col.getComparisonBridgeColumnName());
            // XML fields
            column.setXmlPath(col.getXmlPath());
            column.setExtractionType(col.getExtractionType());
            column.setAttributeName(col.getAttributeName());
            column.setDefaultValue(col.getDefaultValue());
            columnMap.put(col.getColName(), column);
        }
        fileTypeConfig.setColumns(columnMap);

        // Map file value bindings from preview request
        if (request.getFileValueBindings() != null && !request.getFileValueBindings().isEmpty()) {
            List<ProductsConfig.FileValueBinding> bindings = request.getFileValueBindings().stream()
                    .filter(b -> b.getEnabled() == null || b.getEnabled())
                    .map(b -> {
                        ProductsConfig.FileValueBinding binding = new ProductsConfig.FileValueBinding();
                        binding.setId(b.getId());
                        binding.setTargetField(b.getTargetField());
                        binding.setSourceRow(b.getSourceRow());
                        binding.setSourceColIndex(b.getSourceColIndex());
                        binding.setSourceStartPosition(b.getSourceStartPosition());
                        binding.setSourceEndPosition(b.getSourceEndPosition());
                        binding.setRegexPattern(b.getRegexPattern());
                        binding.setRegexGroup(b.getRegexGroup());
                        binding.setHeader(b.getHeader());
                        binding.setExtractionMode(b.getExtractionMode() != null ? b.getExtractionMode() : "FIXED_POSITION");
                        binding.setIdentifierColumn(b.getIdentifierColumn());
                        binding.setIdentifierMatchType(b.getIdentifierMatchType());
                        binding.setIdentifierValue(b.getIdentifierValue());
                        binding.setValueExtractionType(b.getValueExtractionType());
                        binding.setValueColumn(b.getValueColumn());
                        binding.setScopeMode(b.getScopeMode());
                        binding.setEnabled(b.getEnabled());
                        return binding;
                    }).collect(java.util.stream.Collectors.toList());
            fileTypeConfig.setFileValueBindings(bindings);
        }

        ProductsConfig.RecontypeConfig recontypeConfig = new ProductsConfig.RecontypeConfig();
        recontypeConfig.setFileTypes(List.of(fileTypeConfig));

        Map<Long, Map<Long, ProductsConfig.RecontypeConfig>> productsMap = new HashMap<>();
        productsMap
                .computeIfAbsent(request.getGlMaintenanceId(), k -> new HashMap<>())
                .put(request.getGlMaintenanceId(), recontypeConfig);

        config.setProducts(productsMap);

        return config;
    }

    private List<ProductsConfig.ReferenceRule> mapReferenceRules(List<ReferenceRuleRequest> rules) {
        return rules.stream().map(req -> {
            ProductsConfig.ReferenceRule rule = new ProductsConfig.ReferenceRule();
            rule.setName(req.getName());
            rule.setFallbackValue(req.getFallbackValue());
            rule.setPriorityOrder(req.getPriorityOrder());
            rule.setType(req.getType() != null ? ProductsConfig.RuleType.valueOf(req.getType().name()) : null);
            rule.setConditionLogic(req.getConditionLogic() != null ? ProductsConfig.ConditionLogic.valueOf(req.getConditionLogic().name()) : null);
            rule.setConditions(mapRuleConditions(req.getConditions()));
            rule.setColIndex(req.getColIndex());
            rule.setStartPosition(req.getStartPosition());
            rule.setEndPosition(req.getEndPosition());
            //Regex
            rule.setRegex(req.getRegex());
            rule.setFlags(req.getFlags());
            rule.setCaptureGroup(req.getCaptureGroup());
            //Substring
            rule.setSubstrStart(req.getSubstrStart());
            rule.setSubstrLen(req.getSubstrLen());
            rule.setTrimResult(req.getTrimResult());
            //combine cols
            rule.setCols(req.getCols());
            rule.setValueSeparator(req.getSeparator());
            rule.setPrefix(req.getPrefix());
            rule.setSuffix(req.getSuffix());
            //xml
            rule.setXmlPath(req.getXmlPath());
            rule.setAttributeName(req.getAttributeName());
            rule.setXmlPaths(req.getXmlPaths());
            // Post-extraction transforms
            rule.setPostProcessSteps(req.getPostProcessSteps());
            return rule;
        }).toList();
    }

    private ProductsConfig.BalanceRule mapBalanceRules(BalanceRuleRequest request) {
        ProductsConfig.BalanceRule balanceRule = new ProductsConfig.BalanceRule();
        balanceRule.setBalanceType(ProductsConfig.BalanceType.valueOf(request.getBalanceType().name()));
        balanceRule.setEnabled(request.getEnabled());
        
        // Only set extractionMethod if it's not null (for FILE_EXTRACTION source type)
        // For DATABASE_QUERY and CALCULATED sources, extractionMethod will be null
        if (request.getExtractionMethod() != null) {
            balanceRule.setExtractionMethod(ProductsConfig.BalanceExtractionMethod.valueOf(request.getExtractionMethod().name()));
        }
        
        //Running Balance
        balanceRule.setBalanceColumnIndex(request.getBalanceColumnIndex());
        //Static value fields
        balanceRule.setStaticColumnIndex(request.getStaticColumnIndex());
        if (request.getStaticRowPosition() != null) {
            balanceRule.setStaticRowPosition(ProductsConfig.StaticRowPosition.valueOf(request.getStaticRowPosition().name()));
        }
        balanceRule.setStaticRowNumber(request.getStaticRowNumber());
        //Row Identifier fields
        balanceRule.setIdentifierColumnIndex(request.getIdentifierColumnIndex());
        // FIX: Use closingBalanceRule's identifierValue, not openingBalanceRule's
        balanceRule.setIdentifierValue(request.getIdentifierValue());
        if (request.getIdentifierMatchType() != null) {
            balanceRule.setIdentifierMatchType(ProductsConfig.IdentifierMatchType.valueOf(request.getIdentifierMatchType().name()));
        }
        balanceRule.setValueColumnIndex(request.getValueColumnIndex());
        //calculation fields
        balanceRule.setCalculationExpression(request.getCalculationExpression());
        balanceRule.setCalculationColumns(request.getCalculationColumns());
        //Regex extraction fields
        balanceRule.setRegexPattern(request.getRegexPattern());
        balanceRule.setRegexColumnIndex(request.getRegexColumnIndex());
        balanceRule.setRegexCaptureGroup(request.getRegexCaptureGroup());
        balanceRule.setRegexFlags(request.getRegexFlags());
        //XML extraction fields
        balanceRule.setXmlRecordPath(request.getXmlRecordPath());
        balanceRule.setXmlValuePath(request.getXmlValuePath());
        balanceRule.setXmlConditionPath(request.getXmlConditionPath());
        balanceRule.setXmlConditionValue(request.getXmlConditionValue());
        //Conditional filtering fields
        balanceRule.setUseConditionalFiltering(request.getUseConditionalFiltering() != null ? request.getUseConditionalFiltering() : false);
        if (request.getSearchDirection() != null) {
            balanceRule.setSearchDirection(ProductsConfig.SearchDirection.valueOf(request.getSearchDirection().name()));
        }
        if (request.getConditionLogic() != null) {
            balanceRule.setConditionLogic(ProductsConfig.ConditionLogic.valueOf(request.getConditionLogic().name()));
        }
        if (request.getConditions() != null && !request.getConditions().isEmpty()) {
            balanceRule.setConditions(request.getConditions().stream()
                    .map(this::mapBalanceCondition)
                    .collect(java.util.stream.Collectors.toList()));
        }
        //common fields
        balanceRule.setFallbackValue(request.getFallbackValue());
        // Balance Verification fields
        balanceRule.setVerifyClosingBalance(request.getVerifyClosingBalance() != null ? request.getVerifyClosingBalance() : false);
        balanceRule.setVerificationWindowSize(request.getVerificationWindowSize() != null ? request.getVerificationWindowSize() : 10);
        balanceRule.setVerificationDebitColIndex(request.getVerificationDebitColIndex());
        balanceRule.setVerificationCreditColIndex(request.getVerificationCreditColIndex());
        balanceRule.setVerificationTranTypeColIndex(request.getVerificationTranTypeColIndex());
        balanceRule.setVerificationAmountColIndex(request.getVerificationAmountColIndex());

        // NEW: Multi-source balance extraction fields
        if (request.getSourceType() != null) {
            balanceRule.setSourceType(request.getSourceType().name());
        }
        balanceRule.setQueryType(request.getQueryType());
        balanceRule.setDatabaseQuery(request.getDatabaseQuery());
        balanceRule.setQueryParameters(request.getQueryParameters());

        return balanceRule;
    }

    private ProductsConfig.BalanceCondition mapBalanceCondition(BalanceConditionRequest request) {
        ProductsConfig.BalanceCondition condition = new ProductsConfig.BalanceCondition();
        condition.setColumnIndex(request.getColumnIndex());
        condition.setMatchType(ProductsConfig.ConditionMatchType.valueOf(request.getMatchType().name()));
        condition.setValue(request.getValue());
        condition.setRegexPattern(request.getRegexPattern());
        condition.setRegexFlags(request.getRegexFlags());
        return condition;
    }

    private List<ProductsConfig.RuleCondition> mapRuleConditions(List<RuleConditionRequest> ruleConditions) {
        if (!ObjectUtils.isEmpty(ruleConditions)) {
            return ruleConditions.stream().map(c -> {
                ProductsConfig.RuleCondition condition = new ProductsConfig.RuleCondition();
                condition.setCaseSensitive(c.getCaseSensitive());
                condition.setCol(c.getCol());
                condition.setOperator(ProductsConfig.ConditionOperator.valueOf(c.getOperator().name()));
                condition.setValue(c.getValue());
                return condition;
            }).toList();
        }
        return new ArrayList<>();
    }

    /**
     * Map RRN Reference Rules from database entities to ProductsConfig format
     */
    private List<ProductsConfig.ReferenceRule> mapEntityRulesToProductConfigRules(
            List<co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.rrnbuilder.ReferenceRule> entityRules) {

        return entityRules.stream().map(entityRule -> {
            ProductsConfig.ReferenceRule rule = new ProductsConfig.ReferenceRule();
            rule.setName(entityRule.getName());
            rule.setFallbackValue(entityRule.getFallbackValue());
            rule.setPriorityOrder(entityRule.getPriorityOrder());
            rule.setType(entityRule.getType() != null ? ProductsConfig.RuleType.valueOf(entityRule.getType().name()) : null);
            rule.setConditionLogic(entityRule.getConditionLogic() != null ? ProductsConfig.ConditionLogic.valueOf(entityRule.getConditionLogic().name()) : null);
            rule.setColIndex(entityRule.getColIndex());
            rule.setStartPosition(entityRule.getStartPosition());
            rule.setEndPosition(entityRule.getEndPosition());

            // Regex fields
            rule.setRegex(entityRule.getRegex());
            rule.setFlags(entityRule.getFlags());
            rule.setCaptureGroup(entityRule.getCaptureGroup());

            // Substring fields
            rule.setSubstrStart(entityRule.getSubstrStart());
            rule.setSubstrLen(entityRule.getSubstrLen());
            rule.setTrimResult(entityRule.getTrimResult());

            // Combine fields
            log.info("***  cols indices {}", entityRule.getCols());
            rule.setCols(entityRule.getCols());
            rule.setValueSeparator(entityRule.getValueSeparator());
            rule.setPrefix(entityRule.getPrefix());
            rule.setSuffix(entityRule.getSuffix());

            // XML fields
            rule.setXmlPath(entityRule.getXmlPath());
            rule.setAttributeName(entityRule.getAttributeName());
            rule.setXmlPaths(entityRule.getXmlPaths());

            // Post-extraction transforms
            rule.setPostProcessSteps(entityRule.getPostProcessSteps());

            // Map conditions
            if (!ObjectUtils.isEmpty(entityRule.getConditions())) {
                rule.setConditions(mapEntityConditionsToProductConfigConditions(entityRule.getConditions()));
            }

            return rule;
        }).toList();
    }

    /**
     * Map RuleConditions from database entity format to ProductsConfig format
     */
    private List<ProductsConfig.RuleCondition> mapEntityConditionsToProductConfigConditions(
            List<co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.rrnbuilder.RuleCondition> entityConditions) {

        return entityConditions.stream().map(entityCondition -> {
            ProductsConfig.RuleCondition condition = new ProductsConfig.RuleCondition();
            condition.setCol(entityCondition.getCol());
            condition.setOperator(entityCondition.getOperator() != null ?
                    ProductsConfig.ConditionOperator.valueOf(entityCondition.getOperator().name()) : null);
            condition.setValue(entityCondition.getValue());
            condition.setCaseSensitive(entityCondition.getCaseSensitive());
            return condition;
        }).toList();
    }

    /**
     * Map Balance Rule from database entity to ProductsConfig format
     */
    private ProductsConfig.BalanceRule mapEntityBalanceRuleToProductConfigBalanceRule(
            co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.BalanceRule entityRule) {

        log.info("[ConfigurationLoader] Mapping BalanceRule from DB: id={}, balanceType={}, sourceType={}, queryType={}, queryParameters={}",
                entityRule.getId(),
                entityRule.getBalanceType(),
                entityRule.getSourceType(),
                entityRule.getQueryType(),
                entityRule.getQueryParameters());

        if (entityRule.getCalculationConfig() != null) {
            var calcConfig = entityRule.getCalculationConfig();
            log.info("[ConfigurationLoader] CalculationConfig from DB: useOpeningBalance={}, openingBalanceSource={}, debitOperation={}, creditOperation={}, tranTypeSource={}",
                    calcConfig.getUseOpeningBalance(),
                    calcConfig.getOpeningBalanceSource(),
                    calcConfig.getDebitOperation(),
                    calcConfig.getCreditOperation(),
                    calcConfig.getTranTypeSource());
        }

        ProductsConfig.BalanceRule balanceRule = new ProductsConfig.BalanceRule();
        balanceRule.setId(entityRule.getId());
        balanceRule.setBalanceType(entityRule.getBalanceType() != null ?
                ProductsConfig.BalanceType.valueOf(entityRule.getBalanceType().name()) : null);
        balanceRule.setEnabled(entityRule.getEnabled());
        // Multi-source balance fields
        balanceRule.setSourceType(entityRule.getSourceType() != null ? entityRule.getSourceType().name() : null);
        balanceRule.setQueryType(entityRule.getQueryType());
        balanceRule.setDatabaseQuery(entityRule.getDatabaseQuery());
        balanceRule.setQueryParameters(entityRule.getQueryParameters() != null ? new HashMap<>(entityRule.getQueryParameters()) : null);
        balanceRule.setExtractionMethod(entityRule.getExtractionMethod() != null ?
                ProductsConfig.BalanceExtractionMethod.valueOf(entityRule.getExtractionMethod().name()) : null);

        // Running Balance fields
        balanceRule.setBalanceColumnIndex(entityRule.getBalanceColumnIndex());

        // Static value fields
        balanceRule.setStaticColumnIndex(entityRule.getStaticColumnIndex());
        balanceRule.setStaticRowPosition(entityRule.getStaticRowPosition() != null ?
                ProductsConfig.StaticRowPosition.valueOf(entityRule.getStaticRowPosition().name()) : null);
        balanceRule.setStaticRowNumber(entityRule.getStaticRowNumber());

        // Row Identifier fields
        balanceRule.setIdentifierColumnIndex(entityRule.getIdentifierColumnIndex());
        balanceRule.setIdentifierValue(entityRule.getIdentifierValue());
        balanceRule.setIdentifierMatchType(entityRule.getIdentifierMatchType() != null ?
                ProductsConfig.IdentifierMatchType.valueOf(entityRule.getIdentifierMatchType().name()) : null);
        balanceRule.setValueColumnIndex(entityRule.getValueColumnIndex());

        // Calculation fields
        balanceRule.setCalculationExpression(entityRule.getCalculationExpression());
        balanceRule.setCalculationColumns(entityRule.getCalculationColumns());

        // Regex extraction fields
        balanceRule.setRegexPattern(entityRule.getRegexPattern());
        balanceRule.setRegexColumnIndex(entityRule.getRegexColumnIndex());
        balanceRule.setRegexCaptureGroup(entityRule.getRegexCaptureGroup());
        balanceRule.setRegexFlags(entityRule.getRegexFlags());

        // XML extraction fields
        balanceRule.setXmlRecordPath(entityRule.getXmlRecordPath());
        balanceRule.setXmlValuePath(entityRule.getXmlValuePath());
        balanceRule.setXmlConditionPath(entityRule.getXmlConditionPath());
        balanceRule.setXmlConditionValue(entityRule.getXmlConditionValue());

        // Conditional filtering fields
        balanceRule.setUseConditionalFiltering(entityRule.getUseConditionalFiltering() != null ? entityRule.getUseConditionalFiltering() : false);
        if (entityRule.getSearchDirection() != null) {
            balanceRule.setSearchDirection(ProductsConfig.SearchDirection.valueOf(entityRule.getSearchDirection().name()));
        }
        if (entityRule.getConditionLogic() != null) {
            balanceRule.setConditionLogic(ProductsConfig.ConditionLogic.valueOf(entityRule.getConditionLogic().name()));
        }
        if (entityRule.getConditions() != null && !entityRule.getConditions().isEmpty()) {
            balanceRule.setConditions(entityRule.getConditions().stream()
                    .map(this::mapEntityBalanceConditionToProductConfig)
                    .collect(java.util.stream.Collectors.toList()));
        }

        // Common fields
        balanceRule.setFallbackValue(entityRule.getFallbackValue());
        // Balance Verification fields
        balanceRule.setVerifyClosingBalance(entityRule.getVerifyClosingBalance() != null ? entityRule.getVerifyClosingBalance() : false);
        balanceRule.setVerificationWindowSize(entityRule.getVerificationWindowSize() != null ? entityRule.getVerificationWindowSize() : 10);
        balanceRule.setVerificationDebitColIndex(entityRule.getVerificationDebitColIndex());
        balanceRule.setVerificationCreditColIndex(entityRule.getVerificationCreditColIndex());
        balanceRule.setVerificationTranTypeColIndex(entityRule.getVerificationTranTypeColIndex());
        balanceRule.setVerificationAmountColIndex(entityRule.getVerificationAmountColIndex());

        // CALCULATED source: pass through embedded calculation config + transaction filters
        balanceRule.setCalculationConfig(entityRule.getCalculationConfig());
        balanceRule.setTransactionFilters(entityRule.getTransactionFilters());

        return balanceRule;
    }

    private ProductsConfig.BalanceCondition mapEntityBalanceConditionToProductConfig( BalanceCondition entityCondition) {
        ProductsConfig.BalanceCondition condition = new ProductsConfig.BalanceCondition();
        condition.setColumnIndex(entityCondition.getColumnIndex());
        condition.setMatchType(ProductsConfig.ConditionMatchType.valueOf(entityCondition.getMatchType().name()));
        condition.setValue(entityCondition.getValue());
        condition.setRegexPattern(entityCondition.getRegexPattern());
        condition.setRegexFlags(entityCondition.getRegexFlags());
        return condition;
    }
}
