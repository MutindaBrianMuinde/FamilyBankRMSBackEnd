package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.services;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig.ProductsConfig;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions.ProductConfigNotFoundException;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.GFRColumnConfigRequest;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.GFRProductConfigRequest;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.balancebuilder.BalanceRuleRequest;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.rrnbuilder.ReferenceRuleRequest;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.rrnbuilder.RuleConditionRequest;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.*;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.repos.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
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
    private final GFRLineFilterRepo lineFilterRepository;

    public ProductsConfig loadFromDatabase(Long glMaintenanceId, String mgtType, Long configId) {
        try {
            log.info("Loading product config from database {}", (glMaintenanceId + mgtType + "_CONFIG").toUpperCase());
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

            GFRLineFilter lineFilter = lineFilterRepository.findByFileType(gfileType.getId())
                    .orElseThrow(() -> new ProductConfigNotFoundException("Transaction type filters for GFR configuration not found"));

            return mapToProductsConfig(product.get(), gfrReconType, gfileType, lineFilter, trantypeFilter);
        } catch (Exception e) {
            e.printStackTrace();
            throw new ProductConfigNotFoundException("Product GFR configurations not found");
        }
    }

    private ProductsConfig mapToProductsConfig(GFRProductConfig product,
                                               GFRReconTypeConfig reconType,
                                               GFRFiletypeConfig fileType,
                                               GFRLineFilter lineFilter,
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
        fileTypeConfig.setTotalColumns(fileType.getTotalColumns());
        fileTypeConfig.setDelimiter(fileType.getDelimiter());
        fileTypeConfig.setParsingMethod(fileType.getParsingMethod());
        fileTypeConfig.setAmountFormat(fileType.getAmountFormat());
        // XML fields
        fileTypeConfig.setRecordPath(fileType.getRecordPath());
        fileTypeConfig.setNamespace(fileType.getNamespace());
        fileTypeConfig.setUseNamespace(fileType.getUseNamespace());

        // setup Linefilters
        ProductsConfig.LineFilter lineFilterConfig = new ProductsConfig.LineFilter();
        lineFilterConfig.setLineIdentifierType(lineFilter.getLineIdentifierType());
        lineFilterConfig.setLineIdentifierValue(lineFilter.getLineIdentifierValue());
        lineFilterConfig.setSkipHeaderLines(lineFilter.getSkipHeaderLines());
        lineFilterConfig.setSkipFooterLines(lineFilter.getSkipFooterLines());

        // setup trantype filters
        ProductsConfig.TrantypeFilter trantypeFilterConfig = new ProductsConfig.TrantypeFilter();
        trantypeFilterConfig.setTranTypeIdentifier(trantypeFilter.getTranTypeIdentifier());
        trantypeFilterConfig.setTranTypeIdentifierValue(trantypeFilter.getTranTypeIdentifierValue());
        trantypeFilterConfig.setColName(trantypeFilter.getColName());
        trantypeFilterConfig.setDebitIdentifier(trantypeFilter.getDebitIdentifier());
        trantypeFilterConfig.setCreditIdentifier(trantypeFilter.getCreditIdentifier());

        fileTypeConfig.setLineFilter(lineFilterConfig);
        fileTypeConfig.setTrantypeFilter(trantypeFilterConfig);

        // Map columns
        Map<String, ProductsConfig.Column> columnsMap = new HashMap<>();
        for (GFRFileColumnConfig columnEntity : fileType.getColumns()) {
            ProductsConfig.Column column = new ProductsConfig.Column();
            column.setIndex(columnEntity.getColIndex());
            column.setHeader(columnEntity.getHeader());
            column.setFormat(columnEntity.getFormat());
            column.setMandatory(columnEntity.getMandatory() != null ? columnEntity.getMandatory() : true);
            column.setStartPosition(columnEntity.getStartPosition());
            column.setEndPosition(columnEntity.getEndPosition());
            // XML fields
            column.setXmlPath(columnEntity.getXmlPath());
            column.setExtractionType(columnEntity.getExtractionType());
            column.setAttributeName(columnEntity.getAttributeName());
            column.setDefaultValue(columnEntity.getDefaultValue());
            columnsMap.put(columnEntity.getColName(), column);
        }
        fileTypeConfig.setColumns(columnsMap);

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
        fileTypeConfig.setDelimiter(request.getDelimiter());
        fileTypeConfig.setParsingMethod(request.getParsingMethod());
        fileTypeConfig.setAmountFormat(request.getAmountFormat());
        fileTypeConfig.setTotalColumns(request.getTotalColumns());
        // XML fields
        fileTypeConfig.setRecordPath(request.getRecordPath());
        fileTypeConfig.setNamespace(request.getNamespace());
        fileTypeConfig.setUseNamespace(request.getUseNamespace());

        // setup Linefilters
        ProductsConfig.LineFilter lineFilter = new ProductsConfig.LineFilter();
        lineFilter.setLineIdentifierType(request.getLineFilter().getLineIdentifierType());
        lineFilter.setLineIdentifierValue(request.getLineFilter().getLineIdentifierValue());
        lineFilter.setSkipHeaderLines(request.getLineFilter().getSkipHeaderLines());
        lineFilter.setSkipFooterLines(request.getLineFilter().getSkipFooterLines());

        // setup trantype filters
        ProductsConfig.TrantypeFilter trantypeFilter = new ProductsConfig.TrantypeFilter();
        trantypeFilter.setTranTypeIdentifier(request.getTrantypeFilter().getTranTypeIdentifier());
        trantypeFilter.setTranTypeIdentifierValue(request.getTrantypeFilter().getTranTypeIdentifierValue());
        trantypeFilter.setColName(request.getTrantypeFilter().getColName());
        trantypeFilter.setDebitIdentifier(request.getTrantypeFilter().getDebitIdentifier());
        trantypeFilter.setCreditIdentifier(request.getTrantypeFilter().getCreditIdentifier());

        fileTypeConfig.setLineFilter(lineFilter);
        fileTypeConfig.setTrantypeFilter(trantypeFilter);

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
            // XML fields
            column.setXmlPath(col.getXmlPath());
            column.setExtractionType(col.getExtractionType());
            column.setAttributeName(col.getAttributeName());
            column.setDefaultValue(col.getDefaultValue());
            columnMap.put(col.getColName(), column);
        }
        fileTypeConfig.setColumns(columnMap);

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
        return rules.stream().map(req-> {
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
            return rule;
        }).toList();
    }

    private ProductsConfig.BalanceRule mapBalanceRules(BalanceRuleRequest request){
        ProductsConfig.BalanceRule balanceRule = new ProductsConfig.BalanceRule();
        balanceRule.setBalanceType(ProductsConfig.BalanceType.valueOf(request.getBalanceType().name()));
        balanceRule.setEnabled(request.getEnabled());
        balanceRule.setExtractionMethod(ProductsConfig.BalanceExtractionMethod.valueOf(request.getExtractionMethod().name()));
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
        //common fields
        balanceRule.setFallbackValue(request.getFallbackValue());

        return balanceRule;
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
}