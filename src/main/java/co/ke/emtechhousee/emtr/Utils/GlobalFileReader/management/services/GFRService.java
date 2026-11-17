package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.services;

import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.repository.FileConfigRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.enums.ReconType;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig.LineFilterRuleInfo;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig.ReconTypeFileInfo;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.Balances;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.TransactionRecord;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions.DuplicateResourceException;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions.FileReaderException;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions.PreviewTransactionsNotFoundException;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions.ProductConfigNotFoundException;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.components.PreviewCacheService;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.components.TransactionFilePreview;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.GFRColumnConfigRequest;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.GFRProductConfigRequest;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.GFRTrantypeFilterRequest;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.FileValueBindingRequest;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.LineFilterRuleRequest;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.balancebuilder.BalanceConfigRequest;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.balancebuilder.BalanceRuleRequest;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.balancebuilder.BalanceConditionRequest;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.rrnbuilder.ReferencePipelineRequest;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.rrnbuilder.ReferenceRuleRequest;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.rrnbuilder.RuleConditionRequest;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.response.BalanceExtractionResult;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.response.GFRFileReconTypeResponse;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.response.PreviewPageDTO;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.interfaces.GFRConfig;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.interfaces.GFRFileReconType;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.*;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.BalanceConfig;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.BalanceRule;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.BalanceExtractionMethod;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.BalanceType;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.IdentifierMatchType;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.StaticRowPosition;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.rrnbuilder.ReferencePipeline;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.rrnbuilder.ReferenceRule;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.rrnbuilder.RuleCondition;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.rrnbuilder.enums.ConditionLogic;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.AmountAdjustment;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.AmountAdjustmentRequest;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.repos.GFRFileColumnConfigRepo;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.repos.GFRFiletypeConfigRepo;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.repos.GFRProductConfigRepo;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.repos.GFRReconTypeConfigRepo;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.utils.CachedPreview;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.utils.TransactionUtils;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Repository.ReconMgtRepo;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.util.Pair;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.ObjectUtils;
import org.springframework.util.StringUtils;

import javax.annotation.processing.FilerException;
import java.io.FileNotFoundException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

import static co.ke.emtechhousee.emtr.Auth.AuthenticationModule.Security.UserRequestContext.getCurrentUser;


@Slf4j
@Service
@RequiredArgsConstructor
public class GFRService {

    private final GFRFileColumnConfigRepo columnConfigRepo;
    private final GFRReconTypeConfigRepo reconTypeConfigRepo;
    private final GFRProductConfigRepo productConfigRepo;
    private final GFRFiletypeConfigRepo filetypeConfigRepo;
    private final ReconMgtRepo reconMgtRepo;
    private final TransactionFilePreview transactionFilePreview;
    private final TransactionUtils transactionUtils;
    private final PreviewCacheService previewCacheService;
    private final BalanceBuilderService balanceBuilderService;
    private final co.ke.emtechhousee.emtr.Utils.GlobalFileReader.XMLFileReader xmlFileReader;
    private final GlMaintenanceRepository glMaintenanceRepository;
    private final FileConfigRepository fileConfigRepository;

    @Transactional(rollbackFor = Exception.class)
    public void addGFRConfiguration(GFRProductConfigRequest req) {
        try {
            if (productConfigRepo.existsByGlMaintenanceIdAndFileConfigId(req.getGlMaintenanceId(), req.getFileConfigId())) {
                throw new DuplicateResourceException("Product config already exists");
            }

            // Create and save column configs
            List<GFRFileColumnConfig> columnConfigs = new ArrayList<>();

            // Create and save file type config
            GFRFiletypeConfig filetypeConfig = new GFRFiletypeConfig();
            filetypeConfig.setGlMaintenanceId(req.getGlMaintenanceId());
            filetypeConfig.setFileConfigId(req.getFileConfigId());
            filetypeConfig.setConfigName(req.getConfigName());
            filetypeConfig.setDelimiter(req.getDelimiter());
            filetypeConfig.setCustomDelimiter(req.getCustomDelimiter());
            filetypeConfig.setSkipLines(req.getSkipLines());
            filetypeConfig.setSheetIndex(req.getSheetIndex());
            if (req.getDataSheetIndexes() != null && !req.getDataSheetIndexes().isEmpty()) {
                filetypeConfig.setDataSheetIndexes(req.getDataSheetIndexes().stream()
                        .map(Object::toString).collect(Collectors.joining(",")));
            }
            filetypeConfig.setTotalColumns(req.getTotalColumns());
            filetypeConfig.setAmountFormat(req.getAmountFormat());
            filetypeConfig.setCustomDelimiter(req.getDelimiter());
            filetypeConfig.setParsingMethod(req.getParsingMethod());
            // XML fields
            filetypeConfig.setRecordPath(req.getRecordPath());
            filetypeConfig.setNamespace(req.getNamespace());
            filetypeConfig.setUseNamespace(req.getUseNamespace());
            // AI reading settings
            filetypeConfig.setAlwaysUseAiRead(req.getAlwaysUseAiRead() != null ? req.getAlwaysUseAiRead() : false);
            filetypeConfig.setAiParsingSuggestion(req.getAiParsingSuggestion());
            filetypeConfig.setAiParsingSuggestionReason(req.getAiParsingSuggestionReason());

            for (GFRColumnConfigRequest configRequest : req.getColumns()) {
                GFRFileColumnConfig columnConfig = new GFRFileColumnConfig();
                columnConfig.setColName(configRequest.getColName());
                columnConfig.setColIndex(configRequest.getColIndex());
                columnConfig.setFormat(configRequest.getFormat());
                columnConfig.setMandatory(configRequest.getMandatory());
                columnConfig.setType(configRequest.getType());
                columnConfig.setHeader(configRequest.getHeader());
                columnConfig.setStartPosition(configRequest.getStartPosition());
                columnConfig.setEndPosition(configRequest.getEndPosition());
                //column extraction params
                columnConfig.setAdvancedType(configRequest.getAdvancedType());
                columnConfig.setRegexPattern(configRequest.getRegexPattern());
                columnConfig.setRegexGroup(configRequest.getRegexGroup());
                columnConfig.setBridgeColumnName(configRequest.getBridgeColumnName());
                columnConfig.setComparisonSourceColumnName(configRequest.getComparisonSourceColumnName());
                columnConfig.setComparisonBridgeColumnName(configRequest.getComparisonBridgeColumnName());
                // XML fields
                columnConfig.setXmlPath(configRequest.getXmlPath());
                columnConfig.setExtractionType(configRequest.getExtractionType());
                columnConfig.setAttributeName(configRequest.getAttributeName());
                columnConfig.setDefaultValue(configRequest.getDefaultValue());
                columnConfig.setFiletypeConfig(filetypeConfig); // Set parent reference
                columnConfigs.add(columnConfig);
            }

            filetypeConfig.setColumns(columnConfigs);

            // Map file value bindings
            if (req.getFileValueBindings() != null && !req.getFileValueBindings().isEmpty()) {
                List<GFRFileValueBinding> valueBindings = req.getFileValueBindings().stream()
                        .map(b -> {
                            GFRFileValueBinding binding = new GFRFileValueBinding();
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
                            binding.setIdentifierMatchType(b.getIdentifierMatchType() != null ? b.getIdentifierMatchType() : "CONTAINS");
                            binding.setIdentifierValue(b.getIdentifierValue());
                            binding.setValueExtractionType(b.getValueExtractionType() != null ? b.getValueExtractionType() : "SAME_CELL_AFTER_MARKER");
                            binding.setValueColumn(b.getValueColumn());
                            binding.setScopeMode(b.getScopeMode() != null ? b.getScopeMode() : "GLOBAL");
                            binding.setEnabled(b.getEnabled() != null ? b.getEnabled() : true);
                            binding.setFiletypeConfig(filetypeConfig);
                            return binding;
                        }).collect(Collectors.toList());
                filetypeConfig.setFileValueBindings(valueBindings);
            }

            // Map multi-filter rules directly to filetypeConfig
            if (req.getLineFilters() != null && !req.getLineFilters().isEmpty()) {
                List<LineFilterRule> rules = req.getLineFilters().stream()
                        .map(ruleReq -> {
                            // Normalize legacy not_* types
                            String normalizedType = normalizeLegacyFilterType(ruleReq.getType());
                            Boolean isNegated = ruleReq.getNegate() != null ? ruleReq.getNegate() : isLegacyNegatedType(ruleReq.getType());
                            
                            LineFilterRule rule = LineFilterRule.builder()
                                    .type(normalizedType)
                                    .value(ruleReq.getValue())
                                    .enabled(ruleReq.getEnabled() != null ? ruleReq.getEnabled() : true)
                                    .priority(ruleReq.getPriority() != null ? ruleReq.getPriority() : 0)
                                    .regexFlags(ruleReq.getRegexFlags())
                                    .captureGroup(ruleReq.getCaptureGroup() != null ? ruleReq.getCaptureGroup() : 0)
                                    // Advanced fields with defaults
                                    .applyTo(ruleReq.getApplyTo() != null ? ruleReq.getApplyTo() : "entire_line")
                                    .columnIndex(ruleReq.getColumnIndex())
                                    .negate(isNegated)
                                    .logicOperator(ruleReq.getLogicOperator() != null ? ruleReq.getLogicOperator() : "AND")
                                    .groupId(ruleReq.getGroupId())
                                    .groupLogic(ruleReq.getGroupLogic())
                                    .action(determineAction(normalizedType, ruleReq.getAction()))
                                    .caseSensitive(ruleReq.getCaseSensitive() != null ? ruleReq.getCaseSensitive() : true)
                                    .description(ruleReq.getDescription())
                                    .filetypeConfig(filetypeConfig)
                                    .build();
                            return rule;
                        })
                        .collect(Collectors.toList());
                filetypeConfig.setLineFilters(rules);
            }

            GFRTrantypeFilter trantypeFilter = new GFRTrantypeFilter();
            trantypeFilter.setColName(req.getTrantypeFilter().getColName());
            trantypeFilter.setTranTypeIdentifier(req.getTrantypeFilter().getTranTypeIdentifier());
            trantypeFilter.setTranTypeIdentifierValue(req.getTrantypeFilter().getTranTypeIdentifierValue());
            trantypeFilter.setStaticTranType(req.getTrantypeFilter().getStaticTranType());
            trantypeFilter.setDebitIdentifier(req.getTrantypeFilter().getDebitIdentifier());
            trantypeFilter.setCreditIdentifier(req.getTrantypeFilter().getCreditIdentifier());
            // Array-based identifiers
            trantypeFilter.setDebitIdentifiers(req.getTrantypeFilter().getDebitIdentifiers() != null
                    ? new java.util.ArrayList<>(req.getTrantypeFilter().getDebitIdentifiers()) : new java.util.ArrayList<>());
            trantypeFilter.setCreditIdentifiers(req.getTrantypeFilter().getCreditIdentifiers() != null
                    ? new java.util.ArrayList<>(req.getTrantypeFilter().getCreditIdentifiers()) : new java.util.ArrayList<>());
            // Negative amount handling
            trantypeFilter.setHasNegativeAmounts(req.getTrantypeFilter().getHasNegativeAmounts() != null
                    ? req.getTrantypeFilter().getHasNegativeAmounts() : false);
            trantypeFilter.setNegativeAmountHandling(req.getTrantypeFilter().getNegativeAmountHandling() != null
                    ? req.getTrantypeFilter().getNegativeAmountHandling() : "ignore");
            // Unmatched transaction type fallback
            trantypeFilter.setUnmatchedTranType(req.getTrantypeFilter().getUnmatchedTranType() != null
                    ? req.getTrantypeFilter().getUnmatchedTranType() : "unknown");
            // Per-side identification methods
            trantypeFilter.setDebitIdentifierMethod(req.getTrantypeFilter().getDebitIdentifierMethod());
            trantypeFilter.setCreditIdentifierMethod(req.getTrantypeFilter().getCreditIdentifierMethod());
            trantypeFilter.setFiletypeConfig(filetypeConfig);


            ReferencePipeline referencePipeline = createReferencePipeline(req, filetypeConfig);
            filetypeConfig.setReferencePipeline(referencePipeline);

            // Handle balance config creation
            if (req.getBalanceConfig() != null) {
                BalanceConfig balanceConfig = createBalanceConfig(req.getBalanceConfig(), filetypeConfig);
                filetypeConfig.setBalanceConfig(balanceConfig);
            }

            //update file config with tran type filter config
            filetypeConfig.setTrantypeFilter(trantypeFilter);

            // Create and save recon type config
            GFRReconTypeConfig reconTypeConfig = new GFRReconTypeConfig();
            reconTypeConfig.setGlMaintenanceId(req.getGlMaintenanceId());
            reconTypeConfig.setFileConfigId(req.getFileConfigId());
            reconTypeConfig.setConfigName(req.getConfigName());
            reconTypeConfig.setMgtType(req.getMgtType());
            reconTypeConfig.setFileTypes(List.of(filetypeConfig));

            // Create and save product config
            GFRProductConfig productConfig = new GFRProductConfig();
            productConfig.setGlMaintenanceId(req.getGlMaintenanceId());
            productConfig.setFileConfigId(req.getFileConfigId());
            productConfig.setSessionId(req.getSessionId());
            productConfig.setModuleTypeId(req.getModuleTypeId());
            productConfig.setConfigName(req.getConfigName());
            productConfig.setCreatedAt(new Date());
            productConfig.setCreatedBy(getCurrentUser());
            productConfig.setReconTypes(List.of(reconTypeConfig));

            productConfigRepo.save(productConfig);
        } catch (Exception e) {
            e.printStackTrace();
            log.error("Error saving GFR configuration: {}", e.getMessage(), e);
            throw new RuntimeException("Failed to save GFR configuration: " + e.getMessage(), e);
        }
    }

    private ReferencePipeline createReferencePipeline(GFRProductConfigRequest req, GFRFiletypeConfig existingFiletype) {
        ReferencePipelineRequest pipelineReq = req.getReferencePipeline();
        if (pipelineReq == null) {
            return null;
        }

        // If there is an existing managed pipeline on the filetype, update it (and its rules)
        ReferencePipeline existingPipeline = existingFiletype.getReferencePipeline();
        if (existingPipeline != null) {
            // update metadata
            existingPipeline.setUpdatedBy(getCurrentUser());
            existingPipeline.setUpdatedAt(pipelineReq.getUpdatedAt());
            existingPipeline.setFiletypeConfig(existingFiletype);

            // merge rules: update existing rules by id, create new ones for rules without id
            List<ReferenceRule> currentRules = Optional.ofNullable(existingPipeline.getRules()).orElseGet(ArrayList::new);

            // Map current rules by id for quick lookup
            Map<Long, ReferenceRule> currentById = currentRules.stream()
                    .filter(r -> r.getId() != null)
                    .collect(Collectors.toMap(ReferenceRule::getId, Function.identity()));

            // Update existing rules and add new ones.
            for (ReferenceRuleRequest ruleReq : pipelineReq.getRules()) {
                if (ruleReq.getId() != null && currentById.containsKey(ruleReq.getId())) {
                    ReferenceRule existingRule = currentById.get(ruleReq.getId());
                    updateExistingRuleFromRequest(existingRule, ruleReq);
                    existingRule.setPipeline(existingPipeline);
                } else {
                    ReferenceRule newRule = mapToEntity(ruleReq);
                    newRule.setPipeline(existingPipeline);
                    currentRules.add(newRule);
                }
            }

            // Remove rules not present in the request (sync to match request exactly)
            Set<Long> incomingRuleIds = pipelineReq.getRules().stream()
                    .map(ReferenceRuleRequest::getId)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toSet());
            currentRules.removeIf(rule -> rule.getId() != null && !incomingRuleIds.contains(rule.getId()));

            // ensure the pipeline retains the persistent collection instance
            if (existingPipeline.getRules() == null) {
                existingPipeline.setRules(currentRules);
            }

            log.info("Updated existing pipeline");
            return existingPipeline;
        }

        // No existing pipeline — create a new one
        ReferencePipeline pipeline = ReferencePipeline.builder()
                .createdBy(getCurrentUser())
                .createdAt(pipelineReq.getCreatedAt())
                .updatedBy(getCurrentUser())
                .updatedAt(pipelineReq.getUpdatedAt())
                .filetypeConfig(existingFiletype)
                .build();

        List<ReferenceRule> rules = new ArrayList<>();
        for (ReferenceRuleRequest ruleReq : pipelineReq.getRules()) {
            ReferenceRule rule = mapToEntity(ruleReq);
            rule.setPipeline(pipeline);
            rules.add(rule);
        }

        pipeline.setRules(rules);
        existingFiletype.setReferencePipeline(pipeline);

        return pipeline;
    }

    private void updateExistingRuleFromRequest(ReferenceRule existingRule, ReferenceRuleRequest req) {
        // update scalar fields similar to mapToEntity
        existingRule.setName(req.getName());
        existingRule.setFallbackValue(req.getFallbackValue());
        existingRule.setType(req.getType());
        existingRule.setPriorityOrder(req.getPriorityOrder());
        existingRule.setConditionLogic(req.getConditionLogic() != null ? req.getConditionLogic() : ConditionLogic.AND);
        existingRule.setColIndex(req.getColIndex());

        // Position-based extraction fields (for fixed-width files)
        existingRule.setStartPosition(req.getStartPosition());
        existingRule.setEndPosition(req.getEndPosition());

        existingRule.setRegex(req.getRegex());
        existingRule.setFlags(req.getFlags());
        existingRule.setCaptureGroup(req.getCaptureGroup());

        existingRule.setSubstrStart(req.getSubstrStart());
        existingRule.setSubstrLen(req.getSubstrLen());
        existingRule.setTrimResult(req.getTrimResult());

        existingRule.setCols(req.getCols());
        existingRule.setValueSeparator(req.getSeparator());
        existingRule.setPrefix(req.getPrefix());
        existingRule.setSuffix(req.getSuffix());

        // XML-based extraction fields
        existingRule.setXmlPath(req.getXmlPath());
        existingRule.setAttributeName(req.getAttributeName());
        existingRule.setXmlPaths(req.getXmlPaths());
        // post-extraction transforms
        existingRule.setPostProcessSteps(req.getPostProcessSteps());

        // update conditions
        List<RuleCondition> conditions = req.getConditions() != null
                ? req.getConditions().stream().map(this::toEntityCondition).collect(Collectors.toList())
                : new ArrayList<>();
        existingRule.setConditions(conditions);
    }

    private ReferenceRule mapToEntity(ReferenceRuleRequest req) {
        List<RuleCondition> conditions = req.getConditions() != null
                ? req.getConditions().stream()
                .map(this::toEntityCondition)
                .toList()
                : new ArrayList<>();

        // Now create the correct rule type
        ReferenceRule rule = new ReferenceRule();

        // === Set common fields ===
        rule.setId(req.getId());
        rule.setName(req.getName());
        rule.setFallbackValue(req.getFallbackValue());
        rule.setType(req.getType());
        rule.setPriorityOrder(req.getPriorityOrder());
        rule.setConditions(conditions);
        rule.setConditionLogic(req.getConditionLogic() != null ? req.getConditionLogic() : ConditionLogic.AND);
        rule.setColIndex(req.getColIndex());

        // Position-based extraction fields (for fixed-width files)
        rule.setStartPosition(req.getStartPosition());
        rule.setEndPosition(req.getEndPosition());

        //regex
        rule.setRegex(req.getRegex());
        rule.setFlags(req.getFlags());
        rule.setCaptureGroup(req.getCaptureGroup());
        //substring
        rule.setSubstrStart(req.getSubstrStart());
        rule.setSubstrLen(req.getSubstrLen());
        rule.setTrimResult(true);
        //combine
        rule.setCols(req.getCols());
        rule.setValueSeparator(req.getSeparator());
        rule.setPrefix(req.getPrefix());
        rule.setSuffix(req.getSuffix());
        //xml
        rule.setXmlPath(req.getXmlPath());
        rule.setAttributeName(req.getAttributeName());
        rule.setXmlPaths(req.getXmlPaths());
        // post-extraction transforms
        rule.setPostProcessSteps(req.getPostProcessSteps());

        return rule;
    }

    private RuleCondition toEntityCondition(RuleConditionRequest req) {
        return RuleCondition.builder()
                .col(req.getCol() != null ? req.getCol().intValue() : null)
                .operator(req.getOperator())
                .value(req.getValue())
                .caseSensitive(Boolean.TRUE.equals(req.getCaseSensitive()))
                .build();
    }

    private BalanceConfig createBalanceConfig(BalanceConfigRequest balanceConfigReq, GFRFiletypeConfig filetypeConfig) {
        BalanceConfig balanceConfig = BalanceConfig.builder()
                .enabled(balanceConfigReq.getEnabled())
                .balanceSheetIndex(balanceConfigReq.getBalanceSheetIndex())
                .multiBalanceMode(balanceConfigReq.getMultiBalanceMode() != null ? balanceConfigReq.getMultiBalanceMode() : false)
                .multiBalanceIdentifierCol(balanceConfigReq.getMultiBalanceIdentifierCol())
                .multiBalanceOpeningCol(balanceConfigReq.getMultiBalanceOpeningCol())
                .multiBalanceClosingCol(balanceConfigReq.getMultiBalanceClosingCol())
                .multiBalanceSkipHeaderRows(balanceConfigReq.getMultiBalanceSkipHeaderRows() != null ? balanceConfigReq.getMultiBalanceSkipHeaderRows() : 0)
                .useTransactionFilters(balanceConfigReq.getUseTransactionFilters() != null ? balanceConfigReq.getUseTransactionFilters() : false)
                .filetypeConfig(filetypeConfig)
                .build();

        if (balanceConfigReq.getOpeningBalanceRule() != null) {
            BalanceRule openingRule = createBalanceRule(balanceConfigReq.getOpeningBalanceRule());
            balanceConfig.setOpeningBalanceRule(openingRule);
        }

        if (balanceConfigReq.getClosingBalanceRule() != null) {
            BalanceRule closingRule = createBalanceRule(balanceConfigReq.getClosingBalanceRule());
            balanceConfig.setClosingBalanceRule(closingRule);
        }

        return balanceConfig;
    }

    private BalanceRule createBalanceRule(BalanceRuleRequest ruleReq) {
        BalanceRule rule = BalanceRule.builder()
                .balanceType(BalanceType.valueOf(String.valueOf(ruleReq.getBalanceType())))
                .enabled(ruleReq.getEnabled())
                // NEW: Balance source type (defaults to FILE_EXTRACTION)
                .sourceType(ruleReq.getSourceType() != null ? ruleReq.getSourceType() : co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.enums.BalanceSourceType.FILE_EXTRACTION)
                // Extraction method (for FILE_EXTRACTION source type)
                .extractionMethod(ruleReq.getExtractionMethod() != null ? 
                        BalanceExtractionMethod.valueOf(String.valueOf(ruleReq.getExtractionMethod())) : null)
                .balanceColumnIndex(ruleReq.getBalanceColumnIndex())
                .staticColumnIndex(ruleReq.getStaticColumnIndex())
                .staticRowPosition(ruleReq.getStaticRowPosition() != null ? 
                        StaticRowPosition.valueOf(String.valueOf(ruleReq.getStaticRowPosition())) : null)
                .staticRowNumber(ruleReq.getStaticRowNumber())
                .identifierColumnIndex(ruleReq.getIdentifierColumnIndex())
                .identifierValue(ruleReq.getIdentifierValue())
                .identifierMatchType(ruleReq.getIdentifierMatchType() != null ? 
                        IdentifierMatchType.valueOf(String.valueOf(ruleReq.getIdentifierMatchType())) : null)
                .valueColumnIndex(ruleReq.getValueColumnIndex())
                .calculationExpression(ruleReq.getCalculationExpression())
                .calculationColumns(ruleReq.getCalculationColumns() != null ?
                        new ArrayList<>(ruleReq.getCalculationColumns()) : new ArrayList<>())
                .regexPattern(ruleReq.getRegexPattern())
                .regexFlags(ruleReq.getRegexFlags())
                .regexColumnIndex(ruleReq.getRegexColumnIndex())
                .regexCaptureGroup(ruleReq.getRegexCaptureGroup())
                // XML extraction fields
                .xmlRecordPath(ruleReq.getXmlRecordPath())
                .xmlValuePath(ruleReq.getXmlValuePath())
                .xmlConditionPath(ruleReq.getXmlConditionPath())
                .xmlConditionValue(ruleReq.getXmlConditionValue())
                // Conditional filtering fields
                .useConditionalFiltering(ruleReq.getUseConditionalFiltering() != null ? ruleReq.getUseConditionalFiltering() : false)
                .searchDirection(ruleReq.getSearchDirection())
                .conditionLogic(ruleReq.getConditionLogic())
                // NEW: DATABASE_QUERY source type fields
                .queryType(ruleReq.getQueryType())
                .databaseQuery(ruleReq.getDatabaseQuery())
                .queryParameters(ruleReq.getQueryParameters())
                .fallbackValue(ruleReq.getFallbackValue())
                .description(ruleReq.getDescription())
                // Balance Verification fields
                .verifyClosingBalance(ruleReq.getVerifyClosingBalance() != null ? ruleReq.getVerifyClosingBalance() : false)
                .verificationWindowSize(ruleReq.getVerificationWindowSize() != null ? ruleReq.getVerificationWindowSize() : 10)
                .verificationDebitColIndex(ruleReq.getVerificationDebitColIndex())
                .verificationCreditColIndex(ruleReq.getVerificationCreditColIndex())
                .verificationTranTypeColIndex(ruleReq.getVerificationTranTypeColIndex())
                .verificationAmountColIndex(ruleReq.getVerificationAmountColIndex())
                .build();

        // Map conditions
        if (ruleReq.getConditions() != null && !ruleReq.getConditions().isEmpty()) {
            List<co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.BalanceCondition> conditions = 
                    ruleReq.getConditions().stream()
                            .map(condReq -> createBalanceCondition(condReq, rule))
                            .collect(java.util.stream.Collectors.toList());
            rule.setConditions(conditions);
        }

        // NEW: Map calculation config (for CALCULATED source type)
        if (ruleReq.getCalculationConfig() != null) {
            rule.setCalculationConfig(createCalculationConfig(ruleReq.getCalculationConfig()));
        }

        // NEW: Map transaction filters (for CALCULATED source type)
        if (ruleReq.getCalculationConfig() != null && 
                ruleReq.getCalculationConfig().getTransactionFilters() != null && 
                !ruleReq.getCalculationConfig().getTransactionFilters().isEmpty()) {
            List<co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.TransactionFilter> transactionFilters = 
                    ruleReq.getCalculationConfig().getTransactionFilters().stream()
                            .map(filterReq -> createTransactionFilter(filterReq, rule))
                            .collect(java.util.stream.Collectors.toList());
            rule.setTransactionFilters(transactionFilters);
        }

        return rule;
    }

    /**
     * Create CalculationConfig entity from DTO
     */
    private co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.CalculationConfig 
            createCalculationConfig(co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.balancebuilder.CalculationConfigRequest configReq) {
        var builder = co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.CalculationConfig.builder()
                .useOpeningBalance(configReq.getUseOpeningBalance())
                .openingBalanceSource(configReq.getOpeningBalanceSource())
                .staticOpeningValue(configReq.getStaticOpeningValue())
                .tranTypeSource(configReq.getTranTypeSource() != null ? configReq.getTranTypeSource() : "use_step2_config")
                .customTranTypeConfig(configReq.getCustomTranTypeConfig())
                .applyTransactionFiltering(configReq.getApplyTransactionFiltering())
                .filterLogic(configReq.getFilterLogic())
                .debitOperation(configReq.getDebitOperation())
                .creditOperation(configReq.getCreditOperation())
                .includeAllTransactions(configReq.getIncludeAllTransactions());

        // Handle opening balance query
        if (configReq.getOpeningBalanceQuery() != null) {
            builder.openingBalanceQuery(configReq.getOpeningBalanceQuery().getQuery());
            builder.openingBalanceQueryParameters(configReq.getOpeningBalanceQuery().getParameters());
        }

        return builder.build();
    }

    /**
     * Create TransactionFilter entity from DTO
     */
    private co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.TransactionFilter 
            createTransactionFilter(co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.balancebuilder.TransactionFilterRequest filterReq, BalanceRule rule) {
        return co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.TransactionFilter.builder()
                .type(filterReq.getType())
                .value(filterReq.getValue())
                .applyTo(filterReq.getApplyTo() != null ? filterReq.getApplyTo() : "entire_line")
                .columnIndex(filterReq.getColumnIndex())
                .action(filterReq.getAction() != null ? filterReq.getAction() : "INCLUDE")
                .regexFlags(filterReq.getRegexFlags())
                .captureGroup(filterReq.getCaptureGroup())
                .negate(filterReq.getNegate())
                .priority(filterReq.getPriority())
                .logicOperator(filterReq.getLogicOperator())
                .caseSensitive(filterReq.getCaseSensitive())
                .enabled(filterReq.getEnabled())
                .balanceRule(rule)
                .build();
    }

    private co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.BalanceCondition 
            createBalanceCondition(BalanceConditionRequest condReq, BalanceRule rule) {
        return co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.model.balancebuilder.BalanceCondition.builder()
                .columnIndex(condReq.getColumnIndex())
                .matchType(condReq.getMatchType())
                .value(condReq.getValue())
                .regexPattern(condReq.getRegexPattern())
                .regexFlags(condReq.getRegexFlags())
                .balanceRule(rule)
                .build();
    }

    @Transactional(rollbackFor = Exception.class)
    public void updateGFRConfiguration(GFRProductConfigRequest req) {
        // Check if product config exists
        GFRProductConfig existingProductConfig = productConfigRepo.findById(req.getId())
                .orElseThrow(() -> new ProductConfigNotFoundException("Product config not found with id: " + req.getId()));

        // Update product config
        existingProductConfig.setGlMaintenanceId(req.getGlMaintenanceId());
        existingProductConfig.setFileConfigId(req.getFileConfigId());
        existingProductConfig.setSessionId(req.getSessionId());
        existingProductConfig.setModuleTypeId(req.getModuleTypeId());
        existingProductConfig.setConfigName(req.getConfigName());
        existingProductConfig.setUpdatedAt(new Date());
        existingProductConfig.setUpdatedBy(getCurrentUser());

        if (!existingProductConfig.getReconTypes().isEmpty()) {
            GFRReconTypeConfig existingReconType = existingProductConfig.getReconTypes().get(0);
            existingReconType.setGlMaintenanceId(req.getGlMaintenanceId());
            existingReconType.setFileConfigId(req.getFileConfigId());
            existingReconType.setConfigName(req.getConfigName());
            existingReconType.setMgtType(req.getMgtType());

            if (!existingReconType.getFileTypes().isEmpty()) {
                GFRFiletypeConfig existingFiletype = existingReconType.getFileTypes().get(0);
                updateFileTypeConfig(existingFiletype, req);
                updateColumnConfigs(existingFiletype, req.getColumns());
                updateLinesFilterConfig(existingFiletype, req.getLineFilters());
                updateTranTypeFilterConfig(existingFiletype, req.getTrantypeFilter());
                createReferencePipeline(req, existingFiletype);
                updateBalanceConfig(existingFiletype, req.getBalanceConfig());
                updateFileValueBindings(existingFiletype, req.getFileValueBindings());
                updateAmountAdjustments(existingFiletype, req);
            } else {
                GFRFiletypeConfig newFiletype = createFileTypeConfig(req);
                existingReconType.setFileTypes(List.of(newFiletype));
            }
        } else {
            GFRReconTypeConfig newReconType = createReconTypeConfig(req);
            existingProductConfig.setReconTypes(List.of(newReconType));
        }

        productConfigRepo.save(existingProductConfig);
    }

    private void updateFileTypeConfig(GFRFiletypeConfig existingFiletype, GFRProductConfigRequest req) {
        existingFiletype.setGlMaintenanceId(req.getGlMaintenanceId());
        existingFiletype.setFileConfigId(req.getFileConfigId());
        existingFiletype.setConfigName(req.getConfigName());
        existingFiletype.setDelimiter(req.getDelimiter());
        existingFiletype.setCustomDelimiter(req.getCustomDelimiter());
        existingFiletype.setSkipLines(req.getSkipLines());
        existingFiletype.setSheetIndex(req.getSheetIndex());
        if (req.getDataSheetIndexes() != null && !req.getDataSheetIndexes().isEmpty()) {
            existingFiletype.setDataSheetIndexes(req.getDataSheetIndexes().stream()
                    .map(Object::toString).collect(Collectors.joining(",")));
        }
        existingFiletype.setCustomDelimiter(req.getDelimiter());
        existingFiletype.setParsingMethod(req.getParsingMethod());
        existingFiletype.setTotalColumns(req.getTotalColumns());
        existingFiletype.setAmountFormat(req.getAmountFormat());
        // XML fields
        existingFiletype.setRecordPath(req.getRecordPath());
        existingFiletype.setNamespace(req.getNamespace());
        existingFiletype.setUseNamespace(req.getUseNamespace());
        // AI reading settings
        existingFiletype.setAlwaysUseAiRead(req.getAlwaysUseAiRead() != null ? req.getAlwaysUseAiRead() : false);
        existingFiletype.setAiParsingSuggestion(req.getAiParsingSuggestion());
        existingFiletype.setAiParsingSuggestionReason(req.getAiParsingSuggestionReason());
        existingFiletype.setAiReadRules(req.getAiReadRules());
    }

    private void updateColumnConfigs(GFRFiletypeConfig filetypeConfig, List<GFRColumnConfigRequest> columnRequests) {
        Map<Long, GFRFileColumnConfig> existingColumnsMap = filetypeConfig.getColumns().stream()
                .collect(Collectors.toMap(GFRFileColumnConfig::getId, Function.identity()));

        List<GFRFileColumnConfig> updatedColumns = new ArrayList<>();

        for (GFRColumnConfigRequest columnReq : columnRequests) {
            GFRFileColumnConfig columnConfig;

            if (columnReq.getId() != null && existingColumnsMap.containsKey(columnReq.getId())) {
                columnConfig = existingColumnsMap.get(columnReq.getId());
                columnConfig.setColName(columnReq.getColName());
                columnConfig.setColIndex(columnReq.getColIndex());
                columnConfig.setFormat(columnReq.getFormat());
                columnConfig.setMandatory(columnReq.getMandatory());
                columnConfig.setType(columnReq.getType());
                columnConfig.setHeader(columnReq.getHeader());
                columnConfig.setStartPosition(columnReq.getStartPosition());
                columnConfig.setEndPosition(columnReq.getEndPosition());
                //column extraction params
                columnConfig.setAdvancedType(columnReq.getAdvancedType());
                columnConfig.setRegexPattern(columnReq.getRegexPattern());
                columnConfig.setRegexGroup(columnReq.getRegexGroup());
                columnConfig.setBridgeColumnName(columnReq.getBridgeColumnName());
                columnConfig.setComparisonSourceColumnName(columnReq.getComparisonSourceColumnName());
                columnConfig.setComparisonBridgeColumnName(columnReq.getComparisonBridgeColumnName());
                // XML fields
                columnConfig.setXmlPath(columnReq.getXmlPath());
                columnConfig.setExtractionType(columnReq.getExtractionType());
                columnConfig.setAttributeName(columnReq.getAttributeName());
                columnConfig.setDefaultValue(columnReq.getDefaultValue());
                existingColumnsMap.remove(columnReq.getId());
            } else {
                columnConfig = new GFRFileColumnConfig();
                columnConfig.setColName(columnReq.getColName());
                columnConfig.setColIndex(columnReq.getColIndex());
                columnConfig.setFormat(columnReq.getFormat());
                columnConfig.setMandatory(columnReq.getMandatory());
                columnConfig.setType(columnReq.getType());
                columnConfig.setHeader(columnReq.getHeader());
                columnConfig.setStartPosition(columnReq.getStartPosition());
                columnConfig.setEndPosition(columnReq.getEndPosition());
                //column extraction params
                columnConfig.setAdvancedType(columnReq.getAdvancedType());
                columnConfig.setRegexPattern(columnReq.getRegexPattern());
                columnConfig.setRegexGroup(columnReq.getRegexGroup());
                columnConfig.setBridgeColumnName(columnReq.getBridgeColumnName());
                columnConfig.setComparisonSourceColumnName(columnReq.getComparisonSourceColumnName());
                columnConfig.setComparisonBridgeColumnName(columnReq.getComparisonBridgeColumnName());
                // XML fields
                columnConfig.setXmlPath(columnReq.getXmlPath());
                columnConfig.setExtractionType(columnReq.getExtractionType());
                columnConfig.setAttributeName(columnReq.getAttributeName());
                columnConfig.setDefaultValue(columnReq.getDefaultValue());
                columnConfig.setFiletypeConfig(filetypeConfig); // Set parent reference for new columns
            }
            updatedColumns.add(columnConfig);
        }

        filetypeConfig.getColumns().clear();
        filetypeConfig.getColumns().addAll(updatedColumns);
    }

    private void updateAmountAdjustments(GFRFiletypeConfig filetypeConfig, GFRProductConfigRequest request) {
        // Set the enabled flag
        filetypeConfig.setAmountComputationEnabled(
                request.getAmountComputationEnabled() != null ? request.getAmountComputationEnabled() : false);

        // Clear and rebuild adjustments
        filetypeConfig.getAmountAdjustments().clear();
        if (request.getAmountAdjustments() != null && !request.getAmountAdjustments().isEmpty()) {
            List<AmountAdjustment> adjustments = request.getAmountAdjustments().stream()
                    .map(adj -> AmountAdjustment.builder()
                            .columnIndex(adj.getColumnIndex())
                            .operation(adj.getOperation() != null ? adj.getOperation() : "ADD")
                            .label(adj.getLabel())
                            .enabled(adj.getEnabled() != null ? adj.getEnabled() : true)
                            .priority(adj.getPriority() != null ? adj.getPriority() : 0)
                            .filetypeConfig(filetypeConfig)
                            .build())
                    .collect(java.util.stream.Collectors.toList());
            filetypeConfig.getAmountAdjustments().addAll(adjustments);
        }
    }

    private void updateFileValueBindings(GFRFiletypeConfig filetypeConfig, List<FileValueBindingRequest> bindingRequests) {
        filetypeConfig.getFileValueBindings().clear();
        if (bindingRequests == null || bindingRequests.isEmpty()) {
            return;
        }
        List<GFRFileValueBinding> updated = bindingRequests.stream()
                .map(b -> {
                    GFRFileValueBinding binding = new GFRFileValueBinding();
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
                    binding.setIdentifierMatchType(b.getIdentifierMatchType() != null ? b.getIdentifierMatchType() : "CONTAINS");
                    binding.setIdentifierValue(b.getIdentifierValue());
                    binding.setValueExtractionType(b.getValueExtractionType() != null ? b.getValueExtractionType() : "SAME_CELL_AFTER_MARKER");
                    binding.setValueColumn(b.getValueColumn());
                    binding.setScopeMode(b.getScopeMode() != null ? b.getScopeMode() : "GLOBAL");
                    binding.setEnabled(b.getEnabled() != null ? b.getEnabled() : true);
                    binding.setFiletypeConfig(filetypeConfig);
                    return binding;
                }).collect(Collectors.toList());
        filetypeConfig.getFileValueBindings().addAll(updated);
    }

    private void updateLinesFilterConfig(GFRFiletypeConfig existingFiletype, List<LineFilterRuleRequest> lineFilterRules) {
        // Create a map of existing rules by ID for efficient lookup
        Map<Long, LineFilterRule> existingRulesMap = new HashMap<>();
        if (existingFiletype.getLineFilters() != null) {
            existingFiletype.getLineFilters().forEach(rule -> {
                if (rule.getId() != null) {
                    existingRulesMap.put(rule.getId(), rule);
                }
            });
        } else {
            existingFiletype.setLineFilters(new ArrayList<>());
        }

        // Process incoming rules
        List<LineFilterRule> updatedRules = new ArrayList<>();
        if (lineFilterRules != null) {
            for (LineFilterRuleRequest ruleReq : lineFilterRules) {
                LineFilterRule rule;

                if (ruleReq.getId() != null && existingRulesMap.containsKey(ruleReq.getId())) {
                    // Update existing rule
                    rule = existingRulesMap.get(ruleReq.getId());
                    String normalizedType = normalizeLegacyFilterType(ruleReq.getType());
                    Boolean isNegated = ruleReq.getNegate() != null ? ruleReq.getNegate() : isLegacyNegatedType(ruleReq.getType());
                    
                    rule.setType(normalizedType);
                    rule.setValue(ruleReq.getValue());
                    rule.setEnabled(ruleReq.getEnabled() != null ? ruleReq.getEnabled() : true);
                    rule.setPriority(ruleReq.getPriority() != null ? ruleReq.getPriority() : 0);
                    rule.setRegexFlags(ruleReq.getRegexFlags());
                    rule.setCaptureGroup(ruleReq.getCaptureGroup() != null ? ruleReq.getCaptureGroup() : 0);
                    // Advanced fields
                    rule.setApplyTo(ruleReq.getApplyTo() != null ? ruleReq.getApplyTo() : "entire_line");
                    rule.setColumnIndex(ruleReq.getColumnIndex());
                    rule.setNegate(isNegated);
                    rule.setLogicOperator(ruleReq.getLogicOperator() != null ? ruleReq.getLogicOperator() : "AND");
                    rule.setGroupId(ruleReq.getGroupId());
                    rule.setGroupLogic(ruleReq.getGroupLogic());
                    rule.setAction(determineAction(normalizedType, ruleReq.getAction()));
                    rule.setCaseSensitive(ruleReq.getCaseSensitive() != null ? ruleReq.getCaseSensitive() : true);
                    rule.setDescription(ruleReq.getDescription());
                    existingRulesMap.remove(ruleReq.getId()); // Mark as processed
                } else {
                    // Create new rule
                    String normalizedType = normalizeLegacyFilterType(ruleReq.getType());
                    Boolean isNegated = ruleReq.getNegate() != null ? ruleReq.getNegate() : isLegacyNegatedType(ruleReq.getType());
                    
                    rule = LineFilterRule.builder()
                            .type(normalizedType)
                            .value(ruleReq.getValue())
                            .enabled(ruleReq.getEnabled() != null ? ruleReq.getEnabled() : true)
                            .priority(ruleReq.getPriority() != null ? ruleReq.getPriority() : 0)
                            .regexFlags(ruleReq.getRegexFlags())
                            .captureGroup(ruleReq.getCaptureGroup() != null ? ruleReq.getCaptureGroup() : 0)
                            // Advanced fields
                            .applyTo(ruleReq.getApplyTo() != null ? ruleReq.getApplyTo() : "entire_line")
                            .columnIndex(ruleReq.getColumnIndex())
                            .negate(isNegated)
                            .logicOperator(ruleReq.getLogicOperator() != null ? ruleReq.getLogicOperator() : "AND")
                            .groupId(ruleReq.getGroupId())
                            .groupLogic(ruleReq.getGroupLogic())
                            .action(determineAction(normalizedType, ruleReq.getAction()))
                            .caseSensitive(ruleReq.getCaseSensitive() != null ? ruleReq.getCaseSensitive() : true)
                            .description(ruleReq.getDescription())
                            .filetypeConfig(existingFiletype)
                            .build();
                }
                updatedRules.add(rule);
            }
        }

        // Clear and set the updated list (orphanRemoval will delete unprocessed rules)
        existingFiletype.getLineFilters().clear();
        existingFiletype.getLineFilters().addAll(updatedRules);
    }

    private void updateTranTypeFilterConfig(GFRFiletypeConfig existingFiletype, GFRTrantypeFilterRequest tranTypeFilterRequest) {
        GFRTrantypeFilter tranTypeFilter = new GFRTrantypeFilter();
        tranTypeFilter.setId(tranTypeFilterRequest.getId());
        tranTypeFilter.setTranTypeIdentifier(tranTypeFilterRequest.getTranTypeIdentifier());
        tranTypeFilter.setTranTypeIdentifierValue(tranTypeFilterRequest.getTranTypeIdentifierValue());
        tranTypeFilter.setStaticTranType(tranTypeFilterRequest.getStaticTranType());
        tranTypeFilter.setDebitIdentifier(tranTypeFilterRequest.getDebitIdentifier());
        tranTypeFilter.setCreditIdentifier(tranTypeFilterRequest.getCreditIdentifier());
        // Array-based identifiers
        tranTypeFilter.setDebitIdentifiers(tranTypeFilterRequest.getDebitIdentifiers() != null
                ? new java.util.ArrayList<>(tranTypeFilterRequest.getDebitIdentifiers()) : new java.util.ArrayList<>());
        tranTypeFilter.setCreditIdentifiers(tranTypeFilterRequest.getCreditIdentifiers() != null
                ? new java.util.ArrayList<>(tranTypeFilterRequest.getCreditIdentifiers()) : new java.util.ArrayList<>());
        // Negative amount handling
        tranTypeFilter.setHasNegativeAmounts(tranTypeFilterRequest.getHasNegativeAmounts() != null
                ? tranTypeFilterRequest.getHasNegativeAmounts() : false);
        tranTypeFilter.setNegativeAmountHandling(tranTypeFilterRequest.getNegativeAmountHandling() != null
                ? tranTypeFilterRequest.getNegativeAmountHandling() : "ignore");
        // Unmatched transaction type fallback
        tranTypeFilter.setUnmatchedTranType(tranTypeFilterRequest.getUnmatchedTranType() != null
                ? tranTypeFilterRequest.getUnmatchedTranType() : "unknown");
        // Per-side identification methods
        tranTypeFilter.setDebitIdentifierMethod(tranTypeFilterRequest.getDebitIdentifierMethod());
        tranTypeFilter.setCreditIdentifierMethod(tranTypeFilterRequest.getCreditIdentifierMethod());
        tranTypeFilter.setFiletypeConfig(existingFiletype);
        tranTypeFilter.setColName(tranTypeFilterRequest.getColName());

        existingFiletype.setTrantypeFilter(tranTypeFilter);
    }
    
    /**
     * Normalize legacy not_* filter types to base types
     */
    private String normalizeLegacyFilterType(String type) {
        if (type == null) {
            return null;
        }
        
        // Remove "not_" prefix from legacy types
        if (type.startsWith("not_")) {
            String baseType = type.substring(4); // Remove "not_"
            log.warn("Legacy filter type '{}' detected. Migrating to '{}' with negate=true", type, baseType);
            return baseType;
        }
        
        return type;
    }
    
    /**
     * Check if filter type is a legacy negated type
     */
    private boolean isLegacyNegatedType(String type) {
        return type != null && type.startsWith("not_");
    }
    
    /**
     * Determine action based on filter type and provided action
     */
    private String determineAction(String type, String providedAction) {
        if (providedAction != null) {
            return providedAction;
        }
        
        // Auto-set action for special types
        if ("skip_header".equals(type) || "skip_footer".equals(type)) {
            return "EXCLUDE";
        }
        
        return "INCLUDE";
    }

    private GFRReconTypeConfig createReconTypeConfig(GFRProductConfigRequest req) {
        GFRReconTypeConfig reconTypeConfig = new GFRReconTypeConfig();
        reconTypeConfig.setGlMaintenanceId(req.getGlMaintenanceId());
        reconTypeConfig.setFileConfigId(req.getFileConfigId());
        reconTypeConfig.setConfigName(req.getConfigName());
        reconTypeConfig.setMgtType(req.getMgtType());

        GFRFiletypeConfig filetypeConfig = createFileTypeConfig(req);
        reconTypeConfig.setFileTypes(List.of(filetypeConfig));

        return reconTypeConfig;
    }

    //TODO update to capture file update on line and trantype filters
    private GFRFiletypeConfig createFileTypeConfig(GFRProductConfigRequest req) {
        GFRFiletypeConfig filetypeConfig = new GFRFiletypeConfig();
        filetypeConfig.setGlMaintenanceId(req.getGlMaintenanceId());
        filetypeConfig.setFileConfigId(req.getFileConfigId());
        filetypeConfig.setConfigName(req.getConfigName());
        filetypeConfig.setDelimiter(req.getDelimiter());
        filetypeConfig.setCustomDelimiter(req.getCustomDelimiter());
        filetypeConfig.setParsingMethod(req.getParsingMethod());
        filetypeConfig.setSkipLines(req.getSkipLines());
        filetypeConfig.setSheetIndex(req.getSheetIndex());
        filetypeConfig.setTotalColumns(req.getTotalColumns());
        filetypeConfig.setAmountFormat(req.getAmountFormat());
        // XML fields
        filetypeConfig.setRecordPath(req.getRecordPath());
        filetypeConfig.setNamespace(req.getNamespace());
        filetypeConfig.setUseNamespace(req.getUseNamespace());
        // AI reading settings
        filetypeConfig.setAlwaysUseAiRead(req.getAlwaysUseAiRead() != null ? req.getAlwaysUseAiRead() : false);
        filetypeConfig.setAiParsingSuggestion(req.getAiParsingSuggestion());
        filetypeConfig.setAiParsingSuggestionReason(req.getAiParsingSuggestionReason());
        filetypeConfig.setAiReadRules(req.getAiReadRules());
        filetypeConfig.setAiReadRules(req.getAiReadRules());

        List<GFRFileColumnConfig> columnConfigs = req.getColumns().stream()
                .map(columnReq -> {
                    GFRFileColumnConfig columnConfig = new GFRFileColumnConfig();
                    columnConfig.setColName(columnReq.getColName());
                    columnConfig.setColIndex(columnReq.getColIndex());
                    columnConfig.setFormat(columnReq.getFormat());
                    columnConfig.setMandatory(columnReq.getMandatory());
                    columnConfig.setType(columnReq.getType());
                    columnConfig.setHeader(columnReq.getHeader());
                    columnConfig.setStartPosition(columnReq.getStartPosition());
                    columnConfig.setEndPosition(columnReq.getEndPosition());
                    //column extraction params
                    columnConfig.setAdvancedType(columnReq.getAdvancedType());
                    columnConfig.setRegexPattern(columnReq.getRegexPattern());
                    columnConfig.setRegexGroup(columnReq.getRegexGroup());
                    columnConfig.setBridgeColumnName(columnReq.getBridgeColumnName());
                    columnConfig.setComparisonSourceColumnName(columnReq.getComparisonSourceColumnName());
                    columnConfig.setComparisonBridgeColumnName(columnReq.getComparisonBridgeColumnName());
                    // XML fields
                    columnConfig.setXmlPath(columnReq.getXmlPath());
                    columnConfig.setExtractionType(columnReq.getExtractionType());
                    columnConfig.setAttributeName(columnReq.getAttributeName());
                    columnConfig.setDefaultValue(columnReq.getDefaultValue());
                    columnConfig.setFiletypeConfig(filetypeConfig); // Set parent reference
                    return columnConfig;
                })
                .collect(Collectors.toList());

        filetypeConfig.setColumns(columnConfigs);
        return filetypeConfig;
    }

    private void updateBalanceConfig(GFRFiletypeConfig existingFiletype, BalanceConfigRequest balanceConfigReq) {
        if (balanceConfigReq != null) {
            BalanceConfig existingBalanceConfig = existingFiletype.getBalanceConfig();

            if (existingBalanceConfig != null) {
                // Update existing balance config
                existingBalanceConfig.setEnabled(balanceConfigReq.getEnabled());
                existingBalanceConfig.setBalanceSheetIndex(balanceConfigReq.getBalanceSheetIndex());
                existingBalanceConfig.setMultiBalanceMode(balanceConfigReq.getMultiBalanceMode() != null ? balanceConfigReq.getMultiBalanceMode() : false);
                existingBalanceConfig.setMultiBalanceIdentifierCol(balanceConfigReq.getMultiBalanceIdentifierCol());
                existingBalanceConfig.setMultiBalanceOpeningCol(balanceConfigReq.getMultiBalanceOpeningCol());
                existingBalanceConfig.setMultiBalanceClosingCol(balanceConfigReq.getMultiBalanceClosingCol());
                existingBalanceConfig.setMultiBalanceSkipHeaderRows(balanceConfigReq.getMultiBalanceSkipHeaderRows() != null ? balanceConfigReq.getMultiBalanceSkipHeaderRows() : 0);
                existingBalanceConfig.setUseTransactionFilters(balanceConfigReq.getUseTransactionFilters() != null ? balanceConfigReq.getUseTransactionFilters() : false);

                // Update opening balance rule
                if (balanceConfigReq.getOpeningBalanceRule() != null) {
                    BalanceRule newOpeningRule = createBalanceRule(balanceConfigReq.getOpeningBalanceRule());
                    existingBalanceConfig.setOpeningBalanceRule(newOpeningRule);
                } else {
                    existingBalanceConfig.setOpeningBalanceRule(null);
                }

                // Update closing balance rule
                if (balanceConfigReq.getClosingBalanceRule() != null) {
                    BalanceRule newClosingRule = createBalanceRule(balanceConfigReq.getClosingBalanceRule());
                    existingBalanceConfig.setClosingBalanceRule(newClosingRule);
                } else {
                    existingBalanceConfig.setClosingBalanceRule(null);
                }
            } else {
                // Create new balance config
                BalanceConfig newBalanceConfig = createBalanceConfig(balanceConfigReq, existingFiletype);
                existingFiletype.setBalanceConfig(newBalanceConfig);
            }
        } else if (existingFiletype.getBalanceConfig() != null) {
            // Remove balance config if not in request
            existingFiletype.setBalanceConfig(null);
        }
    }


    public List<String> getGFRFileTypes() {
        try {
            List<GFRFileReconType> reconTypeList = reconTypeConfigRepo.getFileTypeAndReconTypes();
            List<GFRFileReconTypeResponse> fileTypes = new ArrayList<>();
            for (GFRFileReconType reconType : reconTypeList) {
                GFRFileReconTypeResponse response = new GFRFileReconTypeResponse();
                response.setFileType(reconType.getFileType());
                response.setReconType(reconType.getReconType());

                fileTypes.add(response);
            }
            return fileTypes.stream()
                    .map(GFRFileReconTypeResponse::getFileType)
                    .distinct()
                    .collect(Collectors.toList());
        } catch (Exception e) {
            log.error(e.getMessage());
            throw new RuntimeException("Error while getting GFR file types");
        }
    }

    public List<String> getGFRReconTypes() {
        try {
            List<GFRFileReconType> reconTypeList = reconTypeConfigRepo.getFileTypeAndReconTypes();
            List<GFRFileReconTypeResponse> fileTypes = new ArrayList<>();
            for (GFRFileReconType reconType : reconTypeList) {
                GFRFileReconTypeResponse response = new GFRFileReconTypeResponse();
                response.setFileType(reconType.getFileType());
                response.setReconType(reconType.getReconType());

                fileTypes.add(response);
            }

            return fileTypes.stream()
                    .map(GFRFileReconTypeResponse::getReconType)
                    .distinct()
                    .collect(Collectors.toList());
        } catch (Exception e) {
            log.error(e.getMessage());
            throw new RuntimeException("Error while getting GFR file types");
        }
    }

    public Map<String, Object> getAllGFRConfigs(int page, int size, String sort, String searchTerm) {
        try {

            Pageable pageable = (sort == null || sort.isBlank()) ? PageRequest.of(page, size) : PageRequest.of(page, size, Sort.by(sort));
            String normalizedSearch = StringUtils.hasText(searchTerm) ? searchTerm.trim() : null;
            Page<GFRConfig> gfrConfigs = productConfigRepo.getAllGFRConfigs(normalizedSearch, pageable);

            Map<String, Object> response = new HashMap<>();
            response.put("data", gfrConfigs.getContent());
            response.put("currentPage", gfrConfigs.getNumber());
            response.put("totalItems", gfrConfigs.getTotalElements());
            response.put("totalPages", gfrConfigs.getTotalPages());

            return response;
        } catch (Exception e) {
            log.error(e.getMessage());
            e.printStackTrace();
            throw new RuntimeException("Error while getting GFR configs");
        }
    }

    /**
     * Column names configured on the GL's bridge file, used by the UI to offer
     * "Extract from Bridge" column pickers instead of raw indexes.
     */
    @Transactional(readOnly = true)
    public List<String> getBridgeFileColumnNames(Long glMaintenanceId) {
        Set<String> columnNames = new LinkedHashSet<>();
        List<FileConfig> bridgeFileConfigs = fileConfigRepository
                .findAllByGlMaintenanceIdAndSourceType(glMaintenanceId, SourceType.BRIDGE);
        for (FileConfig bridgeFileConfig : bridgeFileConfigs) {
            productConfigRepo.findByGlMaintenanceIdAndFileConfigId(glMaintenanceId, bridgeFileConfig.getId())
                    .ifPresent(productConfig -> productConfig.getReconTypes().stream()
                            .flatMap(reconType -> reconType.getFileTypes().stream())
                            .flatMap(fileType -> fileType.getColumns().stream())
                            .map(GFRFileColumnConfig::getColName)
                            .filter(Objects::nonNull)
                            .forEach(columnNames::add));
        }
        return new ArrayList<>(columnNames);
    }

    public GFRProductConfig getGFRConfigByProductConfig(Long id) {
        try {
            return productConfigRepo.findById(id)
                    .orElseThrow(() -> new RuntimeException("Configuration not found. Please refresh and try again"));
        } catch (Exception e) {
            log.error(e.getMessage());
            throw new RuntimeException("Error while getting GFR product config");
        }
    }


    @Transactional(rollbackFor = Exception.class)
    public void deleteGFRConfiguration(Long id) {
        GFRProductConfig config = productConfigRepo.findById(id)
                .orElseThrow(() -> new ProductConfigNotFoundException(
                        "GFR product config not found with id " + id));

        log.info("Deleting GFR product config id={} (configName='{}') with {} recon-type children",
                config.getId(), config.getConfigName(),
                config.getReconTypes() == null ? 0 : config.getReconTypes().size());

        productConfigRepo.delete(config);
    }


    public PreviewPageDTO previewGFRConfig(GFRProductConfigRequest previewRequest, String reconDate,
                                           Integer page, Integer size, String sort, String direction, String searchValue, String previewId) throws FileNotFoundException, FilerException {

        log.info("Preview request received - page: {}, size: {}, sort: '{}', search: '{}', previewId: '{}'", 
                page, size, sort, searchValue, previewId);

        final int safePage = (page == null || page < 0) ? 0 : page;
        final int safeSize = (size == null || size <= 0) ? 25 : size;

        List<Object> headers;
        List<List<Object>> dataRows;

        if (!StringUtils.hasText(previewId)) {
            Optional<ReconType> optionalReconType = glMaintenanceRepository.findReconTypeByGlMaintenanceId(previewRequest.getGlMaintenanceId());
            Pair<ReconTypeFileInfo, List<TransactionRecord>> transactions =
                    transactionFilePreview.checkReconciliationFile(reconDate, previewRequest, optionalReconType);

            if (transactions == null || ObjectUtils.isEmpty(transactions.getSecond())) {
                throw new ResourceNotFoundException("Transactions not found");
            }

            List<TransactionRecord> fileTransactions = transactions.getSecond();
            ReconTypeFileInfo fileInfo = transactions.getFirst();

            List<List<Object>> table = transactionUtils.filterTransactions(fileTransactions);
            if (table == null || table.isEmpty()) {
                headers = Collections.emptyList();
                dataRows = Collections.emptyList();
            } else {
                headers = new ArrayList<>(table.get(0));
                dataRows = (table.size() > 1) ? new ArrayList<>(table.subList(1, table.size())) : new ArrayList<>();
            }

            // Store raw file lines from fileInfo if available
            List<String> rawFileLines = fileInfo.getRawFileLines();
            String newPreviewId = previewCacheService.put(headers, dataRows, rawFileLines, fileInfo.getAiReadQuality());
            PreviewPageDTO dto = applySearchSortAndPage(newPreviewId, headers, dataRows, safePage, safeSize, sort, direction, searchValue);
            dto.setPreviewId(newPreviewId);
            dto.setRawFileLines(truncateRawLines(rawFileLines));
            dto.setAiReadQuality(fileInfo.getAiReadQuality());
            return dto;

        } else {
            Optional<CachedPreview> maybe = previewCacheService.get(previewId);
            if (maybe.isEmpty()) {
                throw new FileReaderException("Preview not found or expired. Recreate preview.");
            }
            CachedPreview cached = maybe.get();
            headers = cached.getHeaders();
            dataRows = cached.getRows();
            PreviewPageDTO dto = applySearchSortAndPage(previewId, headers, dataRows, safePage, safeSize, sort, direction, searchValue);
            dto.setPreviewId(previewId);
            dto.setRawFileLines(truncateRawLines(cached.getRawFileLines()));
            dto.setAiReadQuality(cached.getQuality());
            return dto;
        }
    }

    private List<String> truncateRawLines(List<String> lines) {
        if (lines == null) return null;
        int max = 200;
        return lines.size() > max ? new ArrayList<>(lines.subList(0, max)) : lines;
    }

    private PreviewPageDTO applySearchSortAndPage(String previewId, List<Object> headers, List<List<Object>> allRows,
                                                  int page, int size, String sort, String direction, String searchValue) {

        List<List<Object>> rows = new ArrayList<>(allRows);

        if (searchValue != null && !searchValue.trim().isEmpty()) {
            final String q = searchValue.trim().toLowerCase();
            rows = rows.stream()
                    .filter(row -> row.stream().anyMatch(cell -> cell != null && cell.toString().toLowerCase().contains(q)))
                    .collect(Collectors.toList());
        }

        if (sort != null && !sort.trim().isEmpty()) {
            String[] parsed = parseSortParam(sort);
            String sortColumn = parsed[0];
            boolean descending = direction.equalsIgnoreCase("desc") ? true : false;
            
            log.info("Sort request - Column: '{}', Descending: {}, Original sort param: '{}'", 
                    sortColumn, descending, sort);

            // Case-insensitive column name matching
            int columnIndex = -1;
            for (int i = 0; i < headers.size(); i++) {
                if (headers.get(i) != null && headers.get(i).toString().equalsIgnoreCase(sortColumn)) {
                    columnIndex = i;
                    break;
                }
            }

            if (columnIndex >= 0) {
                log.info("Found column '{}' at index {}. Sorting {} rows in {} order", 
                        sortColumn, columnIndex, rows.size(), descending ? "descending" : "ascending");
                
                final int idx = columnIndex; // Make it final for lambda
                
                // Log first few values before sorting
                if (!rows.isEmpty() && log.isDebugEnabled()) {
                    log.debug("Sample values before sort: {}", 
                            rows.stream().limit(3).map(r -> r.get(idx)).collect(Collectors.toList()));
                }
                
                Comparator<List<Object>> comparator = Comparator.comparing(
                        r -> r.get(idx),
                        this::compareCells
                );
                if (descending) comparator = comparator.reversed();
                rows.sort(comparator);
                
                // Log first few values after sorting
                if (!rows.isEmpty() && log.isDebugEnabled()) {
                    log.debug("Sample values after sort: {}", 
                            rows.stream().limit(3).map(r -> r.get(idx)).collect(Collectors.toList()));
                }
                
                log.info("Sorting completed successfully");
            } else {
                log.warn("Sort column '{}' not found in headers. Available columns: {}", 
                        sortColumn, headers);
            }
        }

        long total = rows.size();
        int start = page * size;
        List<List<Object>> pageRows;
        if (start >= rows.size()) {
            pageRows = Collections.emptyList();
        } else {
            int end = Math.min(start + size, rows.size());
            pageRows = rows.subList(start, end);
        }
        int totalPages = (int) Math.ceil((double) total / size);

        PreviewPageDTO dto = new PreviewPageDTO();
        dto.setHeaders(headers);
        dto.setRows(pageRows);
        dto.setPage(page);
        dto.setSize(size);
        dto.setTotalElements(total);
        dto.setTotalPages(totalPages);
        dto.setPreviewId(previewId);
        return dto;
    }

    private String[] parseSortParam(String sort) {
        String s = sort.trim();
        boolean desc = false;
        if (s.startsWith("-")) {
            desc = true;
            s = s.substring(1);
        } else if (s.contains(",") || s.contains(":")) {
            String[] parts = s.split("[,:]", 2);
            s = parts[0].trim();
            if (parts.length > 1) {
                String dir = parts[1].trim().toLowerCase();
                desc = dir.equals("desc") || dir.equals("d");
            }
        }
        return new String[]{s, Boolean.toString(desc)};
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private int compareCells(Object a, Object b) {
        if (a == b) return 0;
        if (a == null) return 1;
        if (b == null) return -1;

        if (a instanceof Number && b instanceof Number) {
            BigDecimal ba = new BigDecimal(a.toString());
            BigDecimal bb = new BigDecimal(b.toString());
            return ba.compareTo(bb);
        }

        if (a instanceof Comparable && a.getClass().isInstance(b)) {
            try {
                return ((Comparable) a).compareTo(b);
            } catch (ClassCastException ignored) {
            }
        }
        return a.toString().compareToIgnoreCase(b.toString());
    }

    public PreviewPageDTO previewGFRRN(GFRProductConfigRequest configRequest, String reconDate, String previewId,
                                       Integer page, Integer size, String sort, String direction, String searchValue) throws FileNotFoundException, FilerException {
        final int safePage = (page == null || page < 0) ? 0 : page;
        final int safeSize = (size == null || size <= 0) ? 25 : size;

        // Step 1: The cached preview is only an id guard; the file is re-read below, so an
        // expired id is rebuilt instead of failing the request.
        String effectivePreviewId = previewId;
        Optional<CachedPreview> existingPreview = (previewId == null || previewId.isBlank())
                ? Optional.empty()
                : previewCacheService.get(previewId);
        if (existingPreview.isEmpty()) {
            log.warn("Preview {} not found or expired; rebuilding it from the file configuration", previewId);
            effectivePreviewId = null;
        } else {
            log.info("Pre-existing cache found {}", previewId);
        }

        // Step 2: Validate that referencePipeline is provided (but allow empty rules)
        if (configRequest.getReferencePipeline() == null) {
            log.warn("No referencePipeline provided, RRNs will not be extracted");
            // Create an empty pipeline so extraction continues but returns null RRNs
            configRequest.setReferencePipeline(new co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.rrnbuilder.ReferencePipelineRequest());
        } else if (configRequest.getReferencePipeline().getRules() == null || configRequest.getReferencePipeline().getRules().isEmpty()) {
            log.warn("ReferencePipeline has no rules, RRNs will not be extracted (or will use globalFallback)");
        }

        log.info("Re-reading file with RRN extraction for preview ID: {}", previewId);

        // Step 3: Re-read the file and extract transactions (same as /preview does)
        Optional<ReconType> optionalReconType = glMaintenanceRepository.findReconTypeByGlMaintenanceId(configRequest.getGlMaintenanceId());
        Pair<ReconTypeFileInfo, List<TransactionRecord>> transactions =
                transactionFilePreview.checkReconciliationFile(reconDate, configRequest, optionalReconType);

        if (transactions == null || ObjectUtils.isEmpty(transactions.getSecond())) {
            throw new PreviewTransactionsNotFoundException("Transactions not found");
        }

        List<TransactionRecord> fileTransactions = transactions.getSecond();
        ReconTypeFileInfo fileInfo = transactions.getFirst();
        log.info("Re-read {} transactions from file", fileTransactions.size());

        // Step 4: Filter transactions to get headers and data rows (RRNs are now included from extraction)
        List<List<Object>> table = transactionUtils.filterTransactions(fileTransactions);
        List<Object> headers;
        List<List<Object>> dataRows;

        if (table == null || table.isEmpty()) {
            headers = Collections.emptyList();
            dataRows = Collections.emptyList();
        } else {
            headers = new ArrayList<>(table.get(0));
            dataRows = (table.size() > 1) ? new ArrayList<>(table.subList(1, table.size())) : new ArrayList<>();
        }

        // Step 5: Update cache with the previewId, or issue a fresh one when it had expired
        List<String> rawFileLines = fileInfo.getRawFileLines();
        if (effectivePreviewId == null) {
            effectivePreviewId = previewCacheService.put(headers, dataRows, rawFileLines, fileInfo.getAiReadQuality());
        } else {
            previewCacheService.evict(effectivePreviewId);
            previewCacheService.put(effectivePreviewId, headers, dataRows, rawFileLines, fileInfo.getAiReadQuality());
        }

        log.info("Updated cache for preview ID {} with {} rows containing extracted RRNs", effectivePreviewId, dataRows.size());

        // Step 6: Apply search, sort, and pagination
        PreviewPageDTO dto = applySearchSortAndPage(effectivePreviewId, headers, dataRows, safePage, safeSize, sort, direction, searchValue);
        dto.setPreviewId(effectivePreviewId);
        dto.setAiReadQuality(fileInfo.getAiReadQuality());

        return dto;
    }

    public BalanceExtractionResult previewGFRBalance(GFRProductConfigRequest configRequest, String reconDate, String previewId)
            throws FileNotFoundException, FilerException {

        // Step 1: Verify the preview exists
        Optional<CachedPreview> existingPreview = previewCacheService.get(previewId);
        if (existingPreview.isEmpty()) {
            log.info("There's no preexisting cache found");
            throw new FileReaderException("Preview not found or expired. Please recreate the preview using /preview endpoint first.");
        } else {
            log.info("Pre-existing cache found for preview ID: {}", previewId);
        }

        // Step 2: Validate balance configuration
        BalanceConfigRequest balanceConfigRequest = configRequest.getBalanceConfig();
        if (balanceConfigRequest == null || !balanceConfigRequest.getEnabled()) {
            log.warn("Balance extraction is not enabled");
            BalanceExtractionResult result = new BalanceExtractionResult();
            result.setStatus(BalanceExtractionResult.ExtractionStatus.FAILED);
            result.addError("Balance extraction is not enabled");
            result.setOpeningSource("Not configured");
            result.setClosingSource("Not configured");
            return result;
        }

        log.info("Re-reading file with balance extraction for preview ID: {}", previewId);

        // Step 3: Re-read the file and extract transactions
        Optional<ReconType> optionalReconType = glMaintenanceRepository.findReconTypeByGlMaintenanceId(configRequest.getGlMaintenanceId());
        Pair<ReconTypeFileInfo, List<TransactionRecord>> transactions =
                transactionFilePreview.checkReconciliationFile(reconDate, configRequest, optionalReconType);

        if (transactions == null || ObjectUtils.isEmpty(transactions.getSecond())) {
            throw new PreviewTransactionsNotFoundException("Transactions not found");
        }

        List<TransactionRecord> fileTransactions = transactions.getSecond();
        ReconTypeFileInfo fileInfo = transactions.getFirst();
        log.info("Re-read {} transactions from file", fileTransactions.size());

        // Step 4: Map balance configuration
        BalanceConfigMapper balanceConfigMapper = new BalanceConfigMapper();
        BalanceConfig balanceConfig = balanceConfigMapper.toEntity(balanceConfigRequest);

        // Step 5: Get raw file data from fileInfo (captured during file reading for Preview action)
        List<String> rawFileLines = fileInfo.getRawFileLines();
        List<org.w3c.dom.Element> xmlElements = fileInfo.getXmlElements();

        if (rawFileLines == null) {
            rawFileLines = new ArrayList<>();
        }

        // Prefer dedicated balance sheet lines when configured (Excel files with separate balance sheet).
        // The balance sheet lines are populated by GlobalFileReader when balanceSheetIndex != null.
        List<String> balanceSheetLines = fileInfo.getBalanceSheetRawLines();
        boolean usingDedicatedBalanceSheet = balanceSheetLines != null && !balanceSheetLines.isEmpty();

        if (rawFileLines.isEmpty() && (xmlElements == null || xmlElements.isEmpty()) && !usingDedicatedBalanceSheet) {
            log.warn("No raw file data available in fileInfo - balance extraction may be limited");
        } else if (xmlElements != null && !xmlElements.isEmpty()) {
            log.info("Using {} XML elements from preview for balance extraction", xmlElements.size());
        } else if (usingDedicatedBalanceSheet) {
            log.info("[GFRService] Using {} dedicated balance sheet lines for balance extraction (balanceSheetIndex={})",
                    balanceSheetLines.size(), fileInfo.getBalanceSheetIndex());
        } else {
            log.info("Using {} raw file lines from preview for balance extraction", rawFileLines.size());
        }

        String account = configRequest.getReconType(); // Use recon type as account identifier
        String delimiter = configRequest.getDelimiter() != null ? configRequest.getDelimiter() : ";";
        
        // Map line filters from request to LineFilterRuleInfo (ALL fields for full filter support)
        List<LineFilterRuleInfo> lineFilters = new ArrayList<>();
        if (configRequest.getLineFilters() != null) {
            for (var filterReq : configRequest.getLineFilters()) {
                LineFilterRuleInfo filterInfo = LineFilterRuleInfo.builder()
                        .type(filterReq.getType())
                        .value(filterReq.getValue())
                        .enabled(filterReq.getEnabled() != null ? filterReq.getEnabled() : true)
                        .priority(filterReq.getPriority() != null ? filterReq.getPriority() : 0)
                        .regexFlags(filterReq.getRegexFlags())
                        .captureGroup(filterReq.getCaptureGroup() != null ? filterReq.getCaptureGroup() : 0)
                        .applyTo(filterReq.getApplyTo() != null ? filterReq.getApplyTo() : "entire_line")
                        .columnIndex(filterReq.getColumnIndex())
                        .negate(filterReq.getNegate() != null ? filterReq.getNegate() : false)
                        .logicOperator(filterReq.getLogicOperator() != null ? filterReq.getLogicOperator() : "AND")
                        .groupId(filterReq.getGroupId())
                        .groupLogic(filterReq.getGroupLogic())
                        .action(filterReq.getAction() != null ? filterReq.getAction() : "INCLUDE")
                        .caseSensitive(filterReq.getCaseSensitive() != null ? filterReq.getCaseSensitive() : true)
                        .description(filterReq.getDescription())
                        .build();
                lineFilters.add(filterInfo);
            }
        }

        // Resolve glAccount and reconDate for DATABASE_QUERY source type parameter binding
        LocalDate parsedReconDate = null;
        String glAccountForQuery = null;
        if (configRequest.getGlMaintenanceId() != null) {
            try {
                parsedReconDate = LocalDate.parse(reconDate);
                GlMaintenance glMaintenance = glMaintenanceRepository.findById(configRequest.getGlMaintenanceId())
                        .orElse(null);
                if (glMaintenance != null) {
                    glAccountForQuery = glMaintenance.getGlNumber();
                }
            } catch (Exception e) {
                log.warn("Could not resolve glAccount/reconDate for query binding: {}", e.getMessage());
            }
        }

        if (Boolean.TRUE.equals(balanceConfig.getMultiBalanceMode())) {
            List<String> linesForMultiBalance = usingDedicatedBalanceSheet ? balanceSheetLines : rawFileLines;
            log.info("Multi-balance mode: extracting from {} lines (dedicated sheet: {})",
                    linesForMultiBalance.size(), usingDedicatedBalanceSheet);

            List<Balances> multiBalances = balanceBuilderService.extractMultipleBalances(
                    balanceConfig, linesForMultiBalance, delimiter);

            BalanceExtractionResult multiResult = new BalanceExtractionResult();
            multiResult.setMultiBalanceMode(true);

            if (multiBalances == null || multiBalances.isEmpty()) {
                multiResult.setStatus(BalanceExtractionResult.ExtractionStatus.FAILED);
                multiResult.setErrors(List.of("No balance entries extracted. Check sheet index, column indexes, and skip header rows configuration."));
                multiResult.setBalancesList(new ArrayList<>());
            } else {


                log.info("Balances multi");
                log.info(multiBalances.toString());

                List<BalanceExtractionResult.MultiBalanceEntry> entries = multiBalances.stream()
                        .map(b -> BalanceExtractionResult.MultiBalanceEntry.builder()
                                .identifier(b.getAccount())
                                .openingBalance(b.getOpeningBalance())
                                .closingBalance(b.getClosingBalance())
                                .build())
                        .collect(Collectors.toList());
                multiResult.setBalancesList(entries);
                multiResult.setStatus(BalanceExtractionResult.ExtractionStatus.SUCCESS);
            }

            log.info("Multi-balance extraction completed: {} entries, status: {}",
                    multiResult.getBalancesList() != null ? multiResult.getBalancesList().size() : 0,
                    multiResult.getStatus());
            return multiResult;
        }

        Balances extractedBalances;
        if (xmlElements != null && !xmlElements.isEmpty() && fileInfo.isXmlParsing()) {
            extractedBalances = balanceBuilderService.extractBalancesFromXML(
                    balanceConfig, fileTransactions, xmlElements, xmlFileReader, account);
        } else {
            boolean useFullFilters = Boolean.TRUE.equals(balanceConfig.getUseTransactionFilters());
            List<String> linesForExtraction;
            if (useFullFilters) {
                linesForExtraction = rawFileLines;
                log.info("[Balance] useTransactionFilters=true — using transaction raw lines ({} lines) for balance extraction", rawFileLines.size());
            } else {
                linesForExtraction = usingDedicatedBalanceSheet ? balanceSheetLines : rawFileLines;
            }
            extractedBalances = balanceBuilderService.extractBalances(
                    balanceConfig, fileTransactions, linesForExtraction, account, delimiter, lineFilters,
                    parsedReconDate, configRequest.getGlMaintenanceId(), glAccountForQuery);
        }

        // Step 6: Build result
        BalanceExtractionResult result = new BalanceExtractionResult();
        List<String> errors = new ArrayList<>();

        result.setOpeningBalance(extractedBalances.getOpeningBalance());
        result.setClosingBalance(extractedBalances.getClosingBalance());

        // Set source descriptions and check for extraction failures
        if (balanceConfig.getOpeningBalanceRule() != null && balanceConfig.getOpeningBalanceRule().getEnabled()) {
            result.setOpeningSource(balanceBuilderService.getBalanceSource(balanceConfig.getOpeningBalanceRule()));
            
            // Only error if extraction completely failed (no extracted value and no fallback)
            if (!extractedBalances.isOpeningExtractionSucceeded() && !extractedBalances.isOpeningUsedFallback()) {
                errors.add("Failed to extract opening balance - using default 0.0");
            }
        } else {
            result.setOpeningSource("Not configured");
        }

        if (balanceConfig.getClosingBalanceRule() != null && balanceConfig.getClosingBalanceRule().getEnabled()) {
            result.setClosingSource(balanceBuilderService.getBalanceSource(balanceConfig.getClosingBalanceRule()));
            
            // Only error if extraction completely failed (no extracted value and no fallback)
            if (!extractedBalances.isClosingExtractionSucceeded() && !extractedBalances.isClosingUsedFallback()) {
                errors.add("Failed to extract closing balance - using default 0.0");
            }
        } else {
            result.setClosingSource("Not configured");
        }

        result.setErrors(errors);

        boolean hasOpening = balanceConfig.getOpeningBalanceRule() == null
                             || !balanceConfig.getOpeningBalanceRule().getEnabled()
                             || extractedBalances.isOpeningExtractionSucceeded()
                             || extractedBalances.isOpeningUsedFallback();
        
        boolean hasClosing = balanceConfig.getClosingBalanceRule() == null
                             || !balanceConfig.getClosingBalanceRule().getEnabled()
                             || extractedBalances.isClosingExtractionSucceeded()
                             || extractedBalances.isClosingUsedFallback();

        if (hasOpening && hasClosing) {
            result.setStatus(BalanceExtractionResult.ExtractionStatus.SUCCESS);
        } else if (hasOpening || hasClosing) {
            result.setStatus(BalanceExtractionResult.ExtractionStatus.PARTIAL);
        } else {
            result.setStatus(BalanceExtractionResult.ExtractionStatus.FAILED);
        }

        log.info("Balance extraction completed - Status: {}, Opening: {}, Closing: {}",
                result.getStatus(), result.getOpeningBalance(), result.getClosingBalance());

        return result;
    }
}
