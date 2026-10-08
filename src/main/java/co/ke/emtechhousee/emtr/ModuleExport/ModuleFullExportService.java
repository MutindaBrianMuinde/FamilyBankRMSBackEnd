package co.ke.emtechhousee.emtr.ModuleExport;

import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Service.SubsidiaryConfigImpl;
import org.springframework.transaction.annotation.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;


import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class ModuleFullExportService {

    private final NamedParameterJdbcTemplate jdbcTemplate;
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private final Map<String, Map<String, String>> tableColumnTypeCache = new HashMap<>();
    private Long cachedFirstSubsidiaryId = null;
    private Long cachedFirstActiveCurrencyId = null;
    private final Map<Long, Long> cachedFirstMatchingConfigByModuleId = new HashMap<>();
    private Long cachedFirstMatchingConfigAny = null;
    private final SubsidiaryConfigImpl subsidiaryConfigImpl;

    
    public Map<String, Object> exportModuleWithChildren(Long moduleTypeId) {
        String moduleTable = resolveTableName("module_type");
        MapSqlParameterSource moduleParams = new MapSqlParameterSource("moduleTypeId", moduleTypeId);

        List<Map<String, Object>> moduleRows = jdbcTemplate.queryForList(
                "SELECT * FROM " + moduleTable + " WHERE id = :moduleTypeId",
                moduleParams
        );

        if (moduleRows.isEmpty()) {
            throw new NoSuchElementException("Module type not found for id=" + moduleTypeId);
        }

        moduleRows.forEach(this::nullifyRollbackFields);

        String moduleName = Objects.toString(moduleRows.get(0).get("module_name"), "UNKNOWN");

        LinkedHashMap<String, List<Map<String, Object>>> tables = new LinkedHashMap<>();
        List<Long> subsidiaryIds = extractDistinctFkIds(moduleRows, "subsidiary_id");
        tables.put("subsidiary", selectByIdIn("subsidiary", subsidiaryIds));

        List<Map<String, Object>> sessionRows = selectByModuleType("module_sessions", moduleTypeId);
        tables.put("module_sessions", sessionRows);

        List<Map<String, Object>> glRows = selectByModuleType("gl_maintenance", moduleTypeId);
        tables.put("gl_maintenance", glRows);

        List<Long> glIds = extractIds(glRows);
        List<Map<String, Object>> glCurrencyRows = selectByForeignKeyIn("gl_maintenance_currencies", "gl_maintenance_id", glIds);
        tables.put("gl_maintenance_currencies", glCurrencyRows);

        List<Long> currencyIds = extractDistinctFkIds(glCurrencyRows, "currency_id");
        tables.put("currency", selectByIdIn("currency", currencyIds));

        tables.put("module_type", moduleRows);
        tables.put("preprocessing_configurations", selectByModuleType("preprocessing_configurations", moduleTypeId));

        // Children dependent on gl_maintenance
        tables.put("file_config", selectByForeignKeyIn("file_config", "gl_maintenance_id", glIds));
        tables.put("recon_file_config", selectByForeignKeyIn("recon_file_config", "gl_maintenance_id", glIds));
        List<Long> fileConfigIds =  extractIds(tables.get("file_config"));
        tables.put("source_location", selectByForeignKeyIn("source_location", "recon_file_config_id", fileConfigIds));
        List<Long> sourceLocationIds = extractIds(tables.get("source_location"));
        tables.put("scheduler_configs", selectByForeignKeyIn("scheduler_configs", "source_location_id", sourceLocationIds));
        tables.put("gfr_products_config", selectByForeignKeyIn("gfr_products_config", "file_config_id", fileConfigIds));
        List<Long> gfrProductConfigIds = extractIds(tables.get("gfr_products_config"));
        tables.put("gfr_recontypes_config", selectByForeignKeyIn("gfr_recontypes_config", "products_config_id", gfrProductConfigIds));
        List<Long> gfrReconTypeConfigIds = extractIds(tables.get("gfr_recontypes_config"));
        tables.put("gfr_filetypes_config", selectByForeignKeyIn("gfr_filetypes_config", "recontype_id", gfrReconTypeConfigIds));
        List<Long> gfrFiletypeConfigIds = extractIds(tables.get("gfr_filetypes_config"));
        tables.put("gfr_columns_config", selectByForeignKeyIn("gfr_columns_config", "filetype_config_id", gfrFiletypeConfigIds));
        tables.put("gfr_line_filter_rules", selectByForeignKeyIn("gfr_line_filter_rules", "filetype_config_id", gfrFiletypeConfigIds));
        tables.put("gfr_file_value_bindings", selectByForeignKeyIn("gfr_file_value_bindings", "filetype_config_id", gfrFiletypeConfigIds));
        tables.put("gfr_trantype_filters", selectByIdIn("gfr_trantype_filters", gfrFiletypeConfigIds));
        List<Long> gfrTranTypeFilterIds = extractIds(tables.get("gfr_trantype_filters"));
        tables.put("gfr_trantype_debit_identifiers", selectByForeignKeyIn("gfr_trantype_debit_identifiers", "trantype_filter_id", gfrTranTypeFilterIds));
        tables.put("gfr_trantype_credit_identifiers", selectByForeignKeyIn("gfr_trantype_credit_identifiers", "trantype_filter_id", gfrTranTypeFilterIds));
        tables.put("reference_pipelines", selectByIdIn("reference_pipelines", gfrFiletypeConfigIds));
        List<Long> referencePipelineIds = extractIds(tables.get("reference_pipelines"));
        tables.put("reference_rules", selectByForeignKeyIn("reference_rules", "pipeline_id", referencePipelineIds));
        List<Long> referenceRuleIds = extractIds(tables.get("reference_rules"));
        tables.put("combine_rule_columns", selectByForeignKeyIn("combine_rule_columns", "rule_id", referenceRuleIds));
        tables.put("combine_rule_xml_paths", selectByForeignKeyIn("combine_rule_xml_paths", "rule_id", referenceRuleIds));
        tables.put("balance_config", selectByIdIn("balance_config", gfrFiletypeConfigIds));
        List<Long> balanceRuleIds = extractDistinctFkIds(tables.get("balance_config"), "opening_balance_rule_id");
        balanceRuleIds.addAll(extractDistinctFkIds(tables.get("balance_config"), "closing_balance_rule_id"));
        balanceRuleIds = new ArrayList<>(new LinkedHashSet<>(balanceRuleIds));
        tables.put("balance_rule", selectByIdIn("balance_rule", balanceRuleIds));
        tables.put("balance_condition", selectByForeignKeyIn("balance_condition", "balance_rule_id", balanceRuleIds));
        tables.put("balance_transaction_filter", selectByForeignKeyIn("balance_transaction_filter", "balance_rule_id", balanceRuleIds));
        tables.put("balance_rule_calculation_columns", selectByForeignKeyIn("balance_rule_calculation_columns", "balance_rule_id", balanceRuleIds));
        tables.put("summary_config", selectByModuleType("summary_config", moduleTypeId));

        List<Map<String, Object>> matchingConfigRows = selectMatchingConfigRows(moduleTypeId);
        tables.put("matching_config", matchingConfigRows);

        // First matching_config dependency (incremental rollout)
        List<Long> matchingConfigIds = extractIds(matchingConfigRows);
        tables.put("transaction_pair_identifier", selectByForeignKeyIn("transaction_pair_identifier", "matching_config_id", matchingConfigIds));
        tables.put("matching_rule_config", selectByForeignKeyIn("matching_rule_config", "matching_config_id", matchingConfigIds));
        List<Long> matchingRuleIds = extractIds(tables.get("matching_rule_config"));
        tables.put("match_condition", selectByForeignKeyIn("match_condition", "matching_rule_config_id", matchingRuleIds));
        tables.put("duplicate_keys_identifiers", selectByIdIn("duplicate_keys_identifiers", matchingConfigIds));
        List<Long> duplicateKeyIds = extractIds(tables.get("duplicate_keys_identifiers"));
        tables.put("duplicate_keys_source_columns", selectByForeignKeyIn("duplicate_keys_source_columns", "duplicate_key_id", duplicateKeyIds));
        tables.put("duplicate_keys_dest_columns", selectByForeignKeyIn("duplicate_keys_dest_columns", "duplicate_key_id", duplicateKeyIds));
        tables.put("charge_identifier", selectByForeignKeyIn("charge_identifier", "matching_config_id", matchingConfigIds));

        List<Map<String, Object>> reconStatusRows = selectByModuleType("recon_statuses", moduleTypeId);
        tables.put("recon_statuses", reconStatusRows);
        List<Long> reconStatusIds = extractIds(reconStatusRows);
        tables.put("status_conditions", selectByForeignKeyIn("status_conditions", "recon_status_id", reconStatusIds));

        sanitizeExportTables(tables);

        Map<String, Object> exportMeta = new LinkedHashMap<>();
        exportMeta.put("export_type", "MODULE_FULL_EXPORT");
        exportMeta.put("exported_at", LocalDateTime.now().toString());
        exportMeta.put("module_name", moduleName);
        exportMeta.put("module_type_id", moduleTypeId);

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("export_meta", exportMeta);
        response.put("tables", tables);
        return response;
    }

    public Map<String, Object> exportGlWithChildren(Long glMaintenanceId) {
        List<Map<String, Object>> glRows = selectByIdIn("gl_maintenance", List.of(glMaintenanceId));
        if (glRows.isEmpty()) {
            throw new NoSuchElementException("GL maintenance not found for id=" + glMaintenanceId);
        }

        glRows.forEach(this::nullifyRollbackFields);

        Map<String, Object> glRow = glRows.get(0);
        String glName = Objects.toString(glRow.get("gl_name"), "UNKNOWN");
        Long moduleTypeId = asLong(glRow.get("module_type_id"));

        LinkedHashMap<String, List<Map<String, Object>>> tables = new LinkedHashMap<>();
        List<Long> currencyIds = extractDistinctFkIds(glRows, "currency_id");
        tables.put("currency", selectByIdIn("currency", currencyIds));
        tables.put("gl_maintenance", glRows);

        List<Map<String, Object>> fileConfigRows = selectByForeignKeyIn("file_config", "gl_maintenance_id", List.of(glMaintenanceId));
        tables.put("file_config", fileConfigRows);

        List<Map<String, Object>> reconFileConfigRows = selectByForeignKeyIn("recon_file_config", "gl_maintenance_id", List.of(glMaintenanceId));
        tables.put("recon_file_config", reconFileConfigRows);

        List<Long> fileConfigIds = extractIds(fileConfigRows);
        tables.put("source_location", selectByForeignKeyIn("source_location", "recon_file_config_id", fileConfigIds));

        List<Map<String, Object>> gfrProductsRows = selectByForeignKeyIn("gfr_products_config", "gl_maintenance_id", List.of(glMaintenanceId));
        tables.put("gfr_products_config", gfrProductsRows);

        List<Long> gfrProductConfigIds = extractIds(gfrProductsRows);
        tables.put("gfr_recontypes_config", selectByForeignKeyIn("gfr_recontypes_config", "products_config_id", gfrProductConfigIds));

        List<Long> gfrReconTypeConfigIds = extractIds(tables.get("gfr_recontypes_config"));
        tables.put("gfr_filetypes_config", selectByForeignKeyIn("gfr_filetypes_config", "recontype_id", gfrReconTypeConfigIds));

        List<Long> gfrFiletypeConfigIds = extractIds(tables.get("gfr_filetypes_config"));
        tables.put("gfr_columns_config", selectByForeignKeyIn("gfr_columns_config", "filetype_config_id", gfrFiletypeConfigIds));
        tables.put("gfr_line_filter_rules", selectByForeignKeyIn("gfr_line_filter_rules", "filetype_config_id", gfrFiletypeConfigIds));
        tables.put("gfr_file_value_bindings", selectByForeignKeyIn("gfr_file_value_bindings", "filetype_config_id", gfrFiletypeConfigIds));
        tables.put("gfr_trantype_filters", selectByIdIn("gfr_trantype_filters", gfrFiletypeConfigIds));

        List<Long> gfrTranTypeFilterIds = extractIds(tables.get("gfr_trantype_filters"));
        tables.put("gfr_trantype_debit_identifiers", selectByForeignKeyIn("gfr_trantype_debit_identifiers", "trantype_filter_id", gfrTranTypeFilterIds));
        tables.put("gfr_trantype_credit_identifiers", selectByForeignKeyIn("gfr_trantype_credit_identifiers", "trantype_filter_id", gfrTranTypeFilterIds));
        tables.put("reference_pipelines", selectByIdIn("reference_pipelines", gfrFiletypeConfigIds));

        List<Long> referencePipelineIds = extractIds(tables.get("reference_pipelines"));
        tables.put("reference_rules", selectByForeignKeyIn("reference_rules", "pipeline_id", referencePipelineIds));

        List<Long> referenceRuleIds = extractIds(tables.get("reference_rules"));
        tables.put("combine_rule_columns", selectByForeignKeyIn("combine_rule_columns", "rule_id", referenceRuleIds));
        tables.put("combine_rule_xml_paths", selectByForeignKeyIn("combine_rule_xml_paths", "rule_id", referenceRuleIds));
        tables.put("balance_config", selectByIdIn("balance_config", gfrFiletypeConfigIds));

        List<Long> balanceRuleIds = extractDistinctFkIds(tables.get("balance_config"), "opening_balance_rule_id");
        balanceRuleIds.addAll(extractDistinctFkIds(tables.get("balance_config"), "closing_balance_rule_id"));
        balanceRuleIds = new ArrayList<>(new LinkedHashSet<>(balanceRuleIds));
        tables.put("balance_rule", selectByIdIn("balance_rule", balanceRuleIds));
        tables.put("balance_condition", selectByForeignKeyIn("balance_condition", "balance_rule_id", balanceRuleIds));
        tables.put("balance_transaction_filter", selectByForeignKeyIn("balance_transaction_filter", "balance_rule_id", balanceRuleIds));
        tables.put("balance_rule_calculation_columns", selectByForeignKeyIn("balance_rule_calculation_columns", "balance_rule_id", balanceRuleIds));

        sanitizeExportTables(tables);

        Map<String, Object> exportMeta = new LinkedHashMap<>();
        exportMeta.put("export_type", "GL_EXPORT");
        exportMeta.put("exported_at", LocalDateTime.now().toString());
        exportMeta.put("gl_name", glName);
        exportMeta.put("gl_maintenance_id", glMaintenanceId);
        exportMeta.put("module_type_id", moduleTypeId);

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("export_meta", exportMeta);
        response.put("tables", tables);
        return response;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> importModuleWithChildren(Map<String, Object> payload) {
        Map<String, Object> tablesWrapper = asMap(payload.get("tables"));
        if (tablesWrapper == null || tablesWrapper.isEmpty()) {
            throw new IllegalArgumentException("Invalid import payload: missing 'tables'");
        }
        validateModuleNameDoesNotExist(tablesWrapper);

        List<String> importOrder = List.of(
                "subsidiary",
                "currency",
                "module_type",
                "preprocessing_configurations",
                "module_sessions",
                "gl_maintenance",
                "gl_maintenance_currencies",
                "summary_config",
                "file_config",
                "recon_file_config",
                "source_location",
                "scheduler_configs",
                "gfr_products_config",
                "gfr_recontypes_config",
                "gfr_filetypes_config",
                "gfr_columns_config",
                "gfr_line_filter_rules",
                "gfr_file_value_bindings",
                "gfr_trantype_filters",
                "gfr_trantype_debit_identifiers",
                "gfr_trantype_credit_identifiers",
                "reference_pipelines",
                "reference_rules",
                "combine_rule_columns",
                "combine_rule_xml_paths",
                "balance_rule",
                "balance_config",
                "balance_condition",
                "balance_transaction_filter",
                "balance_rule_calculation_columns",
                "matching_config",
                "transaction_pair_identifier",
                "matching_rule_config",
                "match_condition",
                "duplicate_keys_identifiers",
                "duplicate_keys_source_columns",
                "duplicate_keys_dest_columns",
                "charge_identifier",
                "recon_statuses",
                "status_conditions"
        );

        Map<String, Map<Long, Long>> idMappings = new HashMap<>();
        Map<String, Integer> insertedCounts = new LinkedHashMap<>();
        Map<String, Set<String>> tableColumnsCache = new HashMap<>();
        Long importedModuleTypeId = null;
        List<Long> importedGlMaintenanceIds = new ArrayList<>();

        for (String logicalTable : importOrder) {
            List<Map<String, Object>> rows = asRows(tablesWrapper.get(logicalTable));
            if (rows.isEmpty()) {
                insertedCounts.put(logicalTable, 0);
                continue;
            }

            String physicalTable;
            try {
                physicalTable = resolveTableName(logicalTable, tableFallbacks(logicalTable));
            } catch (IllegalStateException ex) {
                log.warn("Skipping import table {}: {}", logicalTable, ex.getMessage());
                insertedCounts.put(logicalTable, 0);
                continue;
            }

            Set<String> validColumns = tableColumnsCache.computeIfAbsent(physicalTable, this::getTableColumns);
            int inserted = 0;

            for (Map<String, Object> row : rows) {
                Map<String, Object> data = new LinkedHashMap<>(row);
                Long oldId = asLong(data.get("id"));
                String rowRefToken = data.containsKey("__row_ref") ? Objects.toString(data.get("__row_ref"), null) : null;

                data.remove("id");
                data.remove("__row_ref");
                applyResolvedForeignKeysFromRefs(data, idMappings);
                remapForeignKeys(data, idMappings);
                normalizeLegacyPayload(logicalTable, data);
                remapSummaryGlMaintenanceIds(logicalTable, data, idMappings);
                applyImportDefaults(logicalTable, data, validColumns);
                importedModuleTypeId = applyParentModuleBinding(logicalTable, data, validColumns, importedModuleTypeId);
                applySharedIdentityBinding(logicalTable, data, validColumns, importedModuleTypeId);
                applyGlMaintenanceBinding(logicalTable, data, validColumns, importedGlMaintenanceIds);
                applyImportAuditOverrides(logicalTable, data, validColumns);

                data.entrySet().removeIf(entry -> !validColumns.contains(entry.getKey()));
                if (data.isEmpty()) {
                    continue;
                }

                Long newId = isReferenceNameTable(logicalTable)
                        ? findOrInsertByName(logicalTable, physicalTable, data, validColumns.contains("id"))
                        : insertRow(physicalTable, data, validColumns.contains("id"));
                if (oldId != null && newId != null) {
                    idMappings
                            .computeIfAbsent(logicalTable, k -> new HashMap<>())
                            .put(oldId, newId);
                }
                if (rowRefToken != null && newId != null) {
                    RefToken parsed = parseRefToken(rowRefToken);
                    if (parsed != null) {
                        idMappings
                                .computeIfAbsent(parsed.table(), k -> new HashMap<>())
                                .put(parsed.oldId(), newId);
                    }
                }
                if ("module_type".equals(logicalTable) && newId != null) {
                    importedModuleTypeId = newId;
                }
                if ("gl_maintenance".equals(logicalTable) && newId != null) {
                    importedGlMaintenanceIds.add(newId);
                }
                inserted++;
            }

            insertedCounts.put(logicalTable, inserted);
        }

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("message", "Module import completed");
        response.put("inserted", insertedCounts);
        response.put("importedAt", LocalDateTime.now().toString());
        return response;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> importGlWithChildren(Long moduleTypeId, Map<String, Object> payload) {
        if (moduleTypeId == null) {
            throw new IllegalArgumentException("moduleTypeId is required");
        }

        Map<String, Object> tablesWrapper = asMap(payload.get("tables"));
        if (tablesWrapper == null || tablesWrapper.isEmpty()) {
            throw new IllegalArgumentException("Invalid import payload: missing 'tables'");
        }

        validateModuleTypeExists(moduleTypeId);
        validateGlNameDoesNotExistInModule(moduleTypeId, tablesWrapper);

        List<String> importOrder = List.of(
                "currency",
                "gl_maintenance",
                "file_config",
                "recon_file_config",
                "source_location",
                "gfr_products_config",
                "gfr_recontypes_config",
                "gfr_filetypes_config",
                "gfr_columns_config",
                "gfr_line_filter_rules",
                "gfr_file_value_bindings",
                "gfr_trantype_filters",
                "gfr_trantype_debit_identifiers",
                "gfr_trantype_credit_identifiers",
                "reference_pipelines",
                "reference_rules",
                "combine_rule_columns",
                "combine_rule_xml_paths",
                "balance_rule",
                "balance_config",
                "balance_condition",
                "balance_transaction_filter",
                "balance_rule_calculation_columns"
        );

        Map<String, Map<Long, Long>> idMappings = new HashMap<>();
        Map<String, Integer> insertedCounts = new LinkedHashMap<>();
        Map<String, Set<String>> tableColumnsCache = new HashMap<>();
        List<Long> importedGlMaintenanceIds = new ArrayList<>();

        for (String logicalTable : importOrder) {
            List<Map<String, Object>> rows = asRows(tablesWrapper.get(logicalTable));
            if (rows.isEmpty()) {
                insertedCounts.put(logicalTable, 0);
                continue;
            }

            String physicalTable;
            try {
                physicalTable = resolveTableName(logicalTable, tableFallbacks(logicalTable));
            } catch (IllegalStateException ex) {
                log.warn("Skipping GL import table {}: {}", logicalTable, ex.getMessage());
                insertedCounts.put(logicalTable, 0);
                continue;
            }

            Set<String> validColumns = tableColumnsCache.computeIfAbsent(physicalTable, this::getTableColumns);
            int inserted = 0;

            for (Map<String, Object> row : rows) {
                Map<String, Object> data = new LinkedHashMap<>(row);
                Long oldId = asLong(data.get("id"));
                String rowRefToken = data.containsKey("__row_ref") ? Objects.toString(data.get("__row_ref"), null) : null;

                data.remove("id");
                data.remove("__row_ref");
                applyGlImportModuleRefBinding(data, validColumns, moduleTypeId);
                applyResolvedForeignKeysFromRefs(data, idMappings);
                remapForeignKeys(data, idMappings);
                normalizeLegacyPayload(logicalTable, data);
                applyImportDefaults(logicalTable, data, validColumns);
                applyGlImportModuleBinding(data, validColumns, moduleTypeId);
                applySharedIdentityBinding(logicalTable, data, validColumns, moduleTypeId);
                applyGlMaintenanceBinding(logicalTable, data, validColumns, importedGlMaintenanceIds);
                applyImportAuditOverrides(logicalTable, data, validColumns);

                data.entrySet().removeIf(entry -> !validColumns.contains(entry.getKey()));
                if (data.isEmpty()) {
                    continue;
                }

                Long newId = isReferenceNameTable(logicalTable)
                        ? findOrInsertByName(logicalTable, physicalTable, data, validColumns.contains("id"))
                        : insertRow(physicalTable, data, validColumns.contains("id"));

                if (oldId != null && newId != null) {
                    idMappings
                            .computeIfAbsent(logicalTable, key -> new HashMap<>())
                            .put(oldId, newId);
                }
                if (rowRefToken != null && newId != null) {
                    RefToken parsed = parseRefToken(rowRefToken);
                    if (parsed != null) {
                        idMappings
                                .computeIfAbsent(parsed.table(), key -> new HashMap<>())
                                .put(parsed.oldId(), newId);
                    }
                }
                if ("gl_maintenance".equals(logicalTable) && newId != null) {
                    importedGlMaintenanceIds.add(newId);
                }
                inserted++;
            }

            insertedCounts.put(logicalTable, inserted);
        }

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("message", "GL import completed");
        response.put("inserted", insertedCounts);
        response.put("moduleTypeId", moduleTypeId);
        response.put("importedAt", LocalDateTime.now().toString());
        return response;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> hardDeleteModuleWithChildren(Long moduleTypeId) {
        if (moduleTypeId == null) {
            throw new IllegalArgumentException("moduleTypeId is required");
        }

        List<Map<String, Object>> moduleRows = selectByIdIn("module_type", List.of(moduleTypeId));
        if (moduleRows.isEmpty()) {
            throw new NoSuchElementException("Module type not found for id=" + moduleTypeId);
        }
        if (hasPolicyAssociation(moduleTypeId)) {
            throw new IllegalArgumentException("This module is already associated to a policy and cannot be permanently deleted.");
        }
        if (hasPendingRollbackRequest(moduleTypeId)) {
            throw new IllegalArgumentException(
                    "This module has pending rollback request(s) and cannot be permanently deleted."
            );
        }

        List<Map<String, Object>> sessionRows = selectByModuleType("module_sessions", moduleTypeId);
        List<Map<String, Object>> glRows = selectByModuleType("gl_maintenance", moduleTypeId);
        List<Long> glIds = extractIds(glRows);

        List<Map<String, Object>> fileConfigRows = selectByForeignKeyIn("file_config", "gl_maintenance_id", glIds);
        List<Map<String, Object>> reconFileConfigRows = selectByForeignKeyIn("recon_file_config", "gl_maintenance_id", glIds);
        List<Long> fileConfigIds = extractIds(fileConfigRows);
        List<Long> reconFileConfigIds = extractIds(reconFileConfigRows);
        List<Long> sourceLocationParentIds = new ArrayList<>(fileConfigIds);
        sourceLocationParentIds.addAll(reconFileConfigIds);
        sourceLocationParentIds = new ArrayList<>(new LinkedHashSet<>(sourceLocationParentIds));
        List<Map<String, Object>> sourceLocationRows = selectByForeignKeyIn("source_location", "recon_file_config_id", sourceLocationParentIds);
        List<Long> sourceLocationIds = extractIds(sourceLocationRows);

        List<Map<String, Object>> gfrProductsRows = selectByModuleType("gfr_products_config", moduleTypeId);
        List<Long> gfrProductIds = extractIds(gfrProductsRows);
        List<Map<String, Object>> gfrRecontypeRows = selectByForeignKeyIn("gfr_recontypes_config", "products_config_id", gfrProductIds);
        List<Long> gfrRecontypeIds = extractIds(gfrRecontypeRows);
        List<Map<String, Object>> gfrFiletypeRows = selectByForeignKeyIn("gfr_filetypes_config", "recontype_id", gfrRecontypeIds);
        List<Long> gfrFiletypeIds = extractIds(gfrFiletypeRows);

        List<Map<String, Object>> gfrTranTypeRows = selectByIdIn("gfr_trantype_filters", gfrFiletypeIds);
        List<Long> gfrTranTypeIds = extractIds(gfrTranTypeRows);
        List<Map<String, Object>> referencePipelineRows = selectByIdIn("reference_pipelines", gfrFiletypeIds);
        List<Long> referencePipelineIds = extractIds(referencePipelineRows);
        List<Map<String, Object>> referenceRuleRows = selectByForeignKeyIn("reference_rules", "pipeline_id", referencePipelineIds);
        List<Long> referenceRuleIds = extractIds(referenceRuleRows);
        List<Map<String, Object>> balanceConfigRows = selectByIdIn("balance_config", gfrFiletypeIds);
        List<Long> balanceRuleIds = extractDistinctFkIds(balanceConfigRows, "opening_balance_rule_id");
        balanceRuleIds.addAll(extractDistinctFkIds(balanceConfigRows, "closing_balance_rule_id"));
        balanceRuleIds = new ArrayList<>(new LinkedHashSet<>(balanceRuleIds));

        List<Map<String, Object>> matchingConfigRows = selectMatchingConfigRows(moduleTypeId);
        List<Long> matchingConfigIds = extractIds(matchingConfigRows);
        List<Map<String, Object>> matchingRuleRows = selectByForeignKeyIn("matching_rule_config", "matching_config_id", matchingConfigIds);
        List<Long> matchingRuleIds = extractIds(matchingRuleRows);
        List<Map<String, Object>> duplicateKeyRows = selectByIdIn("duplicate_keys_identifiers", matchingConfigIds);
        List<Long> duplicateKeyIds = extractIds(duplicateKeyRows);

        List<Map<String, Object>> reconStatusRows = selectByModuleType("recon_statuses", moduleTypeId);
        List<Long> reconStatusIds = extractIds(reconStatusRows);

        Map<String, Integer> deleted = new LinkedHashMap<>();
        deleted.put("status_conditions", deleteByForeignKeyIn("status_conditions", "recon_status_id", reconStatusIds));
        deleted.put("match_condition", deleteByForeignKeyIn("match_condition", "matching_rule_config_id", matchingRuleIds));
        deleted.put("matching_rule_config", deleteByForeignKeyIn("matching_rule_config", "matching_config_id", matchingConfigIds));
        deleted.put("transaction_pair_identifier", deleteByForeignKeyIn("transaction_pair_identifier", "matching_config_id", matchingConfigIds));
        deleted.put("charge_identifier", deleteByForeignKeyIn("charge_identifier", "matching_config_id", matchingConfigIds));
        deleted.put("duplicate_keys_source_columns", deleteByForeignKeyIn("duplicate_keys_source_columns", "duplicate_key_id", duplicateKeyIds));
        deleted.put("duplicate_keys_dest_columns", deleteByForeignKeyIn("duplicate_keys_dest_columns", "duplicate_key_id", duplicateKeyIds));
        deleted.put("duplicate_keys_identifiers", deleteByIdIn("duplicate_keys_identifiers", duplicateKeyIds));
        deleted.put("matching_config", deleteByIdIn("matching_config", matchingConfigIds));

        deleted.put("combine_rule_columns", deleteByForeignKeyIn("combine_rule_columns", "rule_id", referenceRuleIds));
        deleted.put("combine_rule_xml_paths", deleteByForeignKeyIn("combine_rule_xml_paths", "rule_id", referenceRuleIds));
        deleted.put("reference_rules", deleteByForeignKeyIn("reference_rules", "pipeline_id", referencePipelineIds));
        deleted.put("reference_pipelines", deleteByIdIn("reference_pipelines", referencePipelineIds));

        deleted.put("gfr_trantype_debit_identifiers", deleteByForeignKeyIn("gfr_trantype_debit_identifiers", "trantype_filter_id", gfrTranTypeIds));
        deleted.put("gfr_trantype_credit_identifiers", deleteByForeignKeyIn("gfr_trantype_credit_identifiers", "trantype_filter_id", gfrTranTypeIds));
        deleted.put("gfr_trantype_filters", deleteByIdIn("gfr_trantype_filters", gfrTranTypeIds));

        deleted.put("balance_rule_calculation_columns", deleteByForeignKeyIn("balance_rule_calculation_columns", "balance_rule_id", balanceRuleIds));
        deleted.put("balance_transaction_filter", deleteByForeignKeyIn("balance_transaction_filter", "balance_rule_id", balanceRuleIds));
        deleted.put("balance_condition", deleteByForeignKeyIn("balance_condition", "balance_rule_id", balanceRuleIds));
        deleted.put("balance_config", deleteByIdIn("balance_config", gfrFiletypeIds));
        deleted.put("balance_rule", deleteByIdIn("balance_rule", balanceRuleIds));

        deleted.put("gfr_columns_config", deleteByForeignKeyIn("gfr_columns_config", "filetype_config_id", gfrFiletypeIds));
        deleted.put("gfr_line_filter_rules", deleteByForeignKeyIn("gfr_line_filter_rules", "filetype_config_id", gfrFiletypeIds));
        deleted.put("gfr_file_value_bindings", deleteByForeignKeyIn("gfr_file_value_bindings", "filetype_config_id", gfrFiletypeIds));
        deleted.put("gfr_filetypes_config", deleteByForeignKeyIn("gfr_filetypes_config", "recontype_id", gfrRecontypeIds));
        deleted.put("gfr_recontypes_config", deleteByForeignKeyIn("gfr_recontypes_config", "products_config_id", gfrProductIds));
        deleted.put("gfr_products_config", deleteByIdIn("gfr_products_config", gfrProductIds));

        deleted.put("scheduler_configs", deleteByForeignKeyIn("scheduler_configs", "source_location_id", sourceLocationIds));
        deleted.put("source_location", deleteByForeignKeyIn("source_location", "recon_file_config_id", sourceLocationParentIds));
        deleted.put("recon_file_config", deleteByForeignKeyIn("recon_file_config", "gl_maintenance_id", glIds));
        deleted.put("gl_balance", deleteByForeignKeyIn("gl_balance", "gl_maintenance_id", glIds));
        deleted.put("file_config", deleteByForeignKeyIn("file_config", "gl_maintenance_id", glIds));
        deleted.put("matches_variance_tracker", deleteByForeignKeyIn("matches_variance_tracker", "gl_maintenance_id", glIds));
        deleted.put("outstanding_variance_tracker", deleteByForeignKeyIn("outstanding_variance_tracker", "gl_maintenance_id", glIds));
//        deleted.put("transactions", deleteByModuleType("transactions", moduleTypeId));
        deleted.put("summary_config", deleteByModuleType("summary_config", moduleTypeId));
        deleted.put("preprocessing_configurations", deleteByModuleType("preprocessing_configurations", moduleTypeId));
        deleted.put("recon_statuses", deleteByModuleType("recon_statuses", moduleTypeId));
        deleted.put("module_sessions", deleteByModuleType("module_sessions", moduleTypeId));
        deleted.put("branch_gl_maintenances", deleteByForeignKeyIn("branch_gl_maintenances", "gl_maintenance_id", glIds));
        deleted.put("gl_maintenance_currencies", deleteByForeignKeyIn("gl_maintenance_currencies", "gl_maintenance_id", glIds));
        deleted.put("gl_maintenance", deleteByModuleType("gl_maintenance", moduleTypeId));
        deleted.put("policy_module", deleteByModuleType("policy_module", moduleTypeId));

        deleted.put("global_rollback_requests", deleteByModuleType("global_rollback_requests", moduleTypeId));
        deleted.put("module_type", deleteByIdIn("module_type", List.of(moduleTypeId)));

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("message", "Module hard delete completed");
        response.put("deleted", deleted);
        response.put("deletedAt", LocalDateTime.now().toString());
        return response;
    }

    private boolean hasPolicyAssociation(Long moduleTypeId) {
        try {
            String policyModuleTable = resolveTableName("policy_module");
            if (!hasColumn(policyModuleTable, "module_type_id")) {
                return false;
            }
            Integer count = jdbcTemplate.queryForObject(
                    "SELECT COUNT(1) FROM " + policyModuleTable + " WHERE module_type_id = :moduleTypeId",
                    new MapSqlParameterSource("moduleTypeId", moduleTypeId),
                    Integer.class
            );
            return count != null && count > 0;
        } catch (IllegalStateException ex) {
            return false;
        }
    }
    private boolean hasPendingRollbackRequest(Long moduleTypeId) {
        try {
            String rollbackTable = resolveTableName("global_rollback_requests");

            if (!hasColumn(rollbackTable, "module_type_id")) {
                return false;
            }

            Integer count = jdbcTemplate.queryForObject(
                    "SELECT COUNT(1) FROM " + rollbackTable +
                            " WHERE module_type_id = :moduleTypeId" +
                            " AND request_status = 'PENDING_APPROVAL'",
                    new MapSqlParameterSource("moduleTypeId", moduleTypeId),
                    Integer.class
            );

            return count != null && count > 0;
        } catch (IllegalStateException ex) {
            return false;
        }
    }

    private void applyImportAuditOverrides(String logicalTable, Map<String, Object> row, Set<String> validColumns) {
        String actorEmail = SecurityContextHolder.getContext().getAuthentication().getName();
        String actor = subsidiaryConfigImpl.getFullNameOrEmail();
        Timestamp now = Timestamp.valueOf(LocalDateTime.now());

        if (validColumns.contains("created_by")) {
            row.put("created_by", actor);
        }
        if (validColumns.contains("created_by_email")) {
            row.put("created_by_email", actorEmail);
        }
        if (validColumns.contains("created_at")) {
            row.put("created_at", now);
        }

        if (validColumns.contains("updated_by")) {
            row.put("updated_by", null);
        }
        if (validColumns.contains("updated_by_email")) {
            row.put("updated_by_email", null);
        }
        if (validColumns.contains("updated_at")) {
            row.put("updated_at", null);
        }
        if (validColumns.contains("deleted_by")) {
            row.put("deleted_by", null);
        }
        if (validColumns.contains("deleted_at")) {
            row.put("deleted_at", null);
        }

        if ("gl_maintenance".equals(logicalTable)) {
            if (validColumns.contains("requested_by")) row.put("requested_by", null);
            if (validColumns.contains("verified_by")) row.put("verified_by", null);
            if (validColumns.contains("reason")) row.put("reason", null);
            if (validColumns.contains("approval_status")) row.put("approval_status", "PENDING");
        }

        if ("recon_statuses".equals(logicalTable)) {
            if (validColumns.contains("reviewed_by")) row.put("reviewed_by", null);
            if (validColumns.contains("reviewed_at")) row.put("reviewed_at", null);
            if (validColumns.contains("review_reason")) row.put("review_reason", null);
            if (validColumns.contains("requested_by")) row.put("requested_by", null);
            if (validColumns.contains("restored_by")) row.put("restored_by", null);
            if (validColumns.contains("restored_at")) row.put("restored_at", null);
            if (validColumns.contains("marked_for_deletion_by")) row.put("marked_for_deletion_by", null);
            if (validColumns.contains("marked_for_deletion_at")) row.put("marked_for_deletion_at", null);
            if (validColumns.contains("marked_for_restoration_by")) row.put("marked_for_restoration_by", null);
            if (validColumns.contains("marked_for_restoration_at")) row.put("marked_for_restoration_at", null);
            if (validColumns.contains("prev_status")) row.put("prev_status", null);
            if (validColumns.contains("status")) row.put("status", "PENDING_ACTIVATION");
        }
    }

    private void validateModuleNameDoesNotExist(Map<String, Object> tablesWrapper) {
        List<Map<String, Object>> moduleRows = asRows(tablesWrapper.get("module_type"));
        if (moduleRows.isEmpty()) {
            throw new IllegalArgumentException("Invalid import payload: missing module_type rows");
        }

        String incomingName = Objects.toString(moduleRows.get(0).get("module_name"), "").trim();
        if (incomingName.isEmpty()) {
            throw new IllegalArgumentException("Invalid import payload: module_type.module_name is required");
        }

        String sql = "SELECT COUNT(1) FROM module_type WHERE lower(module_name) = lower(:moduleName)";
        Integer count = jdbcTemplate.queryForObject(
                sql,
                new MapSqlParameterSource("moduleName", incomingName),
                Integer.class
        );
        if (count != null && count > 0) {
            throw new IllegalArgumentException("Module name already exists: " + incomingName);
        }
    }

    private void validateModuleTypeExists(Long moduleTypeId) {
        String sql = "SELECT COUNT(1) FROM module_type WHERE id = :moduleTypeId";
        Integer count = jdbcTemplate.queryForObject(
                sql,
                new MapSqlParameterSource("moduleTypeId", moduleTypeId),
                Integer.class
        );
        if (count == null || count == 0) {
            throw new NoSuchElementException("Module type not found for id=" + moduleTypeId);
        }
    }

    private void validateGlNameDoesNotExistInModule(Long moduleTypeId, Map<String, Object> tablesWrapper) {
        List<Map<String, Object>> glRows = asRows(tablesWrapper.get("gl_maintenance"));
        if (glRows.isEmpty()) {
            throw new IllegalArgumentException("Invalid import payload: missing gl_maintenance rows");
        }
        if (glRows.size() > 1) {
            throw new IllegalArgumentException("GL import payload must contain exactly one gl_maintenance row");
        }

        String incomingName = Objects.toString(glRows.get(0).get("gl_name"), "").trim();
        if (incomingName.isEmpty()) {
            throw new IllegalArgumentException("Invalid import payload: gl_maintenance.gl_name is required");
        }

        String sql = """
                SELECT COUNT(1)
                FROM gl_maintenance
                WHERE module_type_id = :moduleTypeId
                  AND lower(gl_name) = lower(:glName)
                """;
        Integer count = jdbcTemplate.queryForObject(
                sql,
                new MapSqlParameterSource()
                        .addValue("moduleTypeId", moduleTypeId)
                        .addValue("glName", incomingName),
                Integer.class
        );
        if (count != null && count > 0) {
            throw new IllegalArgumentException("GL name already exists under the selected module: " + incomingName);
        }
    }

    private void applyGlImportModuleRefBinding(Map<String, Object> row, Set<String> validColumns, Long moduleTypeId) {
        if (row == null) {
            return;
        }
        row.remove("__ref_module_type_id");
        if (validColumns.contains("module_type_id")) {
            row.put("module_type_id", moduleTypeId);
        }
    }

    private void applyGlImportModuleBinding(Map<String, Object> row, Set<String> validColumns, Long moduleTypeId) {
        if (validColumns.contains("module_type_id")) {
            row.put("module_type_id", moduleTypeId);
        }
    }

    private Long applyParentModuleBinding(String logicalTable, Map<String, Object> row, Set<String> validColumns, Long importedModuleTypeId) {
        if ("module_type".equals(logicalTable)) {
            return importedModuleTypeId;
        }

        if (("module_sessions".equals(logicalTable)
                || "gl_maintenance".equals(logicalTable)
                || "matching_config".equals(logicalTable)
                || "recon_statuses".equals(logicalTable))
                && validColumns.contains("module_type_id")) {
            if (importedModuleTypeId == null) {
                throw new IllegalStateException("module_type must be imported before " + logicalTable + " to resolve module_type_id.");
            }
            row.put("module_type_id", importedModuleTypeId);
        }
        return importedModuleTypeId;
    }

    private void applySharedIdentityBinding(String logicalTable, Map<String, Object> row, Set<String> validColumns, Long importedModuleTypeId) {
        if (!"matching_config".equals(logicalTable)
                && !"matching_rule_config".equals(logicalTable)
                && !"duplicate_keys_identifiers".equals(logicalTable)
                && !"gfr_trantype_filters".equals(logicalTable)
                && !"reference_pipelines".equals(logicalTable)
                && !"balance_config".equals(logicalTable)) {
            return;
        }
        if (("matching_config".equals(logicalTable)
                || "matching_rule_config".equals(logicalTable)
                || "duplicate_keys_identifiers".equals(logicalTable))
                && importedModuleTypeId == null) {
            throw new IllegalStateException("module_type must be imported before " + logicalTable + " to resolve shared id.");
        }
        if (validColumns.contains("id")) {
            if ("matching_config".equals(logicalTable)) {
                // In this schema, matching_config.id is intentionally shared with module_type.id.
                row.put("id", importedModuleTypeId);
            } else if ("duplicate_keys_identifiers".equals(logicalTable)) {
                // duplicate_keys_identifiers also shares id with matching_config/module_type.
                row.put("id", importedModuleTypeId);
            } else if ("gfr_trantype_filters".equals(logicalTable)
                    || "reference_pipelines".equals(logicalTable)
                    || "balance_config".equals(logicalTable)) {
                Long fkFiletypeId = asLong(row.get("filetype_config_id"));
                if (fkFiletypeId == null) {
                    throw new IllegalArgumentException(logicalTable + ".id could not be resolved (missing mapped filetype_config_id).");
                }
                row.put("id", fkFiletypeId);
            }
        }
        if ("matching_rule_config".equals(logicalTable) && validColumns.contains("matching_config_id")) {
            Long current = asLong(row.get("matching_config_id"));
            if (current == null) {
                row.put("matching_config_id", importedModuleTypeId);
            }
        }
    }

    private void applyGlMaintenanceBinding(String logicalTable, Map<String, Object> row, Set<String> validColumns, List<Long> importedGlMaintenanceIds) {
        if (!("file_config".equals(logicalTable) || "recon_file_config".equals(logicalTable))) {
            return;
        }
        if (!validColumns.contains("gl_maintenance_id")) {
            return;
        }

        Long currentGlId = asLong(row.get("gl_maintenance_id"));
        if (currentGlId != null) {
            return;
        }

        if (importedGlMaintenanceIds.isEmpty()) {
            throw new IllegalStateException("gl_maintenance must be imported before " + logicalTable + " to resolve gl_maintenance_id.");
        }

        if (importedGlMaintenanceIds.size() == 1) {
            row.put("gl_maintenance_id", importedGlMaintenanceIds.get(0));
            return;
        }

        throw new IllegalArgumentException(logicalTable + ".gl_maintenance_id could not be resolved uniquely (multiple gl_maintenance rows imported).");
    }

    private void nullifyRollbackFields(Map<String, Object> row) {
        row.put("last_roll_back_date", null);
        row.put("last_roll_back_verification_date", null);
    }

    private String[] tableFallbacks(String logicalTable) {
        return switch (logicalTable) {
            case "recon_file_config" -> new String[]{"reconfileconfig"};
            case "outstandingvariancetracker" -> new String[]{"outstanding_variance_tracker"};
            case "serialtracker" -> new String[]{"serial_tracker"};
            case "transactionpreference" -> new String[]{"transaction_preference"};
            case "policymodule" -> new String[]{"policy_module"};
            case "gl_balance" -> new String[]{"glbalance"};
            default -> new String[]{};
        };
    }

    private void remapForeignKeys(Map<String, Object> row, Map<String, Map<Long, Long>> idMappings) {
        remapIfPresent(row, "subsidiary_id", idMappings.get("subsidiary"));
        remapIfPresent(row, "currency_id", idMappings.get("currency"));
        remapIfPresent(row, "module_type_id", idMappings.get("module_type"));
        remapIfPresent(row, "session_id", idMappings.get("module_sessions"));
        remapIfPresent(row, "gl_maintenance_id", idMappings.get("gl_maintenance"));
        remapIfPresent(row, "file_config_id", idMappings.get("file_config"));
        remapIfPresent(row, "recon_file_config_id", idMappings.get("file_config"));
        remapIfPresent(row, "source_location_id", idMappings.get("source_location"));
        remapIfPresent(row, "matching_config_id", idMappings.get("matching_config"));
        remapIfPresent(row, "matching_rule_config_id", idMappings.get("matching_rule_config"));
        remapIfPresent(row, "duplicate_key_id", idMappings.get("duplicate_keys_identifiers"));
        // For cross-DB imports, never leave these as raw source IDs when mapping is missing.
        remapIfPresentOrNull(row, "products_config_id", idMappings.get("gfr_products_config"));
        remapIfPresentOrNull(row, "recontype_id", idMappings.get("gfr_recontypes_config"));
        remapIfPresentOrNull(row, "filetype_config_id", idMappings.get("gfr_filetypes_config"));
        remapIfPresentOrNull(row, "trantype_filter_id", idMappings.get("gfr_trantype_filters"));
        remapIfPresentOrNull(row, "pipeline_id", idMappings.get("reference_pipelines"));
        remapIfPresentOrNull(row, "rule_id", idMappings.get("reference_rules"));
        remapIfPresentOrNull(row, "opening_balance_rule_id", idMappings.get("balance_rule"));
        remapIfPresentOrNull(row, "closing_balance_rule_id", idMappings.get("balance_rule"));
        remapIfPresentOrNull(row, "balance_rule_id", idMappings.get("balance_rule"));
    }

    private void remapSummaryGlMaintenanceIds(String logicalTable, Map<String, Object> row, Map<String, Map<Long, Long>> idMappings) {
        if (!"summary_config".equals(logicalTable) || !row.containsKey("gl_maintenance_ids")) {
            return;
        }
        Map<Long, Long> glMap = idMappings.get("gl_maintenance");
        if (glMap == null || glMap.isEmpty()) {
            return;
        }
        Object raw = row.get("gl_maintenance_ids");
        if (raw == null) {
            return;
        }

        if (raw instanceof Collection<?> collection) {
            List<Long> remapped = new ArrayList<>();
            for (Object item : collection) {
                Long oldId = asLong(item);
                if (oldId == null) continue;
                remapped.add(glMap.getOrDefault(oldId, oldId));
            }
            row.put("gl_maintenance_ids", remapped);
            return;
        }

        String text = String.valueOf(raw).trim();
        if (text.isEmpty()) {
            return;
        }
        List<Long> extracted = extractLongs(text);
        if (extracted.isEmpty()) {
            return;
        }
        List<Long> remapped = extracted.stream()
                .map(oldId -> glMap.getOrDefault(oldId, oldId))
                .toList();
        if (text.startsWith("[") && text.endsWith("]")) {
            row.put("gl_maintenance_ids", "[" + joinLongs(remapped, ",") + "]");
        } else {
            row.put("gl_maintenance_ids", joinLongs(remapped, ","));
        }
    }

    private void normalizeLegacyPayload(String logicalTable, Map<String, Object> row) {
        if (!"status_conditions".equals(logicalTable)) {
            return;
        }

        // Backward compatibility: older exports may persist the comparison operator
        // under operation_type while operator is null.
        if (isNullish(row.get("operator"))) {
            Object legacyOperator = row.get("operation_type");
            if (!isNullish(legacyOperator)) {
                row.put("operator", String.valueOf(legacyOperator).trim());
            }
        }

        // Defensive default for order when source payload omits it.
        if (isNullish(row.get("sequence_order"))) {
            row.put("sequence_order", 0);
        }
    }

    private boolean isNullish(Object value) {
        if (value == null) {
            return true;
        }
        if (value instanceof String text) {
            return text.trim().isEmpty() || "null".equalsIgnoreCase(text.trim());
        }
        return false;
    }

    private List<Long> extractLongs(String text) {
        List<Long> ids = new ArrayList<>();
        String[] parts = text.replace("[", "").replace("]", "").split("[^0-9]+");
        for (String part : parts) {
            if (part == null || part.isBlank()) continue;
            try {
                ids.add(Long.parseLong(part));
            } catch (NumberFormatException ignored) {
            }
        }
        return ids;
    }

    private String joinLongs(List<Long> values, String separator) {
        return values.stream().map(String::valueOf).reduce((a, b) -> a + separator + b).orElse("");
    }

    private void applyImportDefaults(String logicalTable, Map<String, Object> row, Set<String> validColumns) {
        if ("module_type".equals(logicalTable) && validColumns.contains("subsidiary_id")) {
            Long currentSubsidiaryId = asLong(row.get("subsidiary_id"));
            if (currentSubsidiaryId == null) {
                Long firstSubsidiaryId = getFirstSubsidiaryId();
                if (firstSubsidiaryId != null) {
                    row.put("subsidiary_id", firstSubsidiaryId);
                }
            }
        }

        if (validColumns.contains("currency_id")) {
            Long currentCurrencyId = asLong(row.get("currency_id"));
            if (currentCurrencyId == null || !currencyExists(currentCurrencyId)) {
                Long activeCurrencyId = getFirstActiveCurrencyId();
                if (activeCurrencyId != null) {
                    row.put("currency_id", activeCurrencyId);
                }
            }
        }

        if ("gfr_products_config".equals(logicalTable) && validColumns.contains("file_config_id")) {
            Long fileConfigId = asLong(row.get("file_config_id"));
            if (fileConfigId == null) {
                throw new IllegalArgumentException("gfr_products_config.file_config_id could not be resolved during import. Re-export module using latest export format.");
            }
        }

        if ("gfr_recontypes_config".equals(logicalTable) && validColumns.contains("products_config_id")) {
            Long productsConfigId = asLong(row.get("products_config_id"));
            if (productsConfigId == null) {
                throw new IllegalArgumentException("gfr_recontypes_config.products_config_id could not be resolved during import.");
            }
        }

        if ("gfr_filetypes_config".equals(logicalTable) && validColumns.contains("recontype_id")) {
            Long reconTypeId = asLong(row.get("recontype_id"));
            if (reconTypeId == null) {
                throw new IllegalArgumentException("gfr_filetypes_config.recontype_id could not be resolved during import.");
            }
        }

        if ("gl_maintenance".equals(logicalTable)) {
            if (validColumns.contains("approval_status")) {
                row.put("approval_status", "PENDING");
            }
            if (validColumns.contains("verified_by")) {
                row.put("verified_by", null);
            }
            if (validColumns.contains("verified_at")) {
                row.put("verified_at", null);
            }
            if (validColumns.contains("reviewed_by")) {
                row.put("reviewed_by", null);
            }
            if (validColumns.contains("reviewed_at")) {
                row.put("reviewed_at", null);
            }
        }

        if ("balance_config".equals(logicalTable)) {
            Long openingRuleId = asLong(row.get("opening_balance_rule_id"));
            Long closingRuleId = asLong(row.get("closing_balance_rule_id"));
            boolean multiBalanceMode = asBoolean(row.get("multi_balance_mode"));
            if (openingRuleId == null && closingRuleId == null && !multiBalanceMode) {
                throw new IllegalArgumentException("balance_config opening/closing balance rule ids could not be resolved during import.");
            }
            if (openingRuleId == null && closingRuleId != null) {
                row.put("opening_balance_rule_id", closingRuleId);
            }
            if (closingRuleId == null && openingRuleId != null) {
                row.put("closing_balance_rule_id", openingRuleId);
            }
        }

        if ("charge_identifier".equals(logicalTable) && validColumns.contains("matching_config_id")) {
            Long matchingConfigId = asLong(row.get("matching_config_id"));
            if (matchingConfigId == null) {
                Long moduleTypeId = asLong(row.get("module_type_id"));
                Long resolved = getFirstMatchingConfigIdForModule(moduleTypeId);
                if (resolved == null) {
                    throw new IllegalArgumentException("charge_identifier.matching_config_id could not be resolved during import.");
                }
                row.put("matching_config_id", resolved);
            }
        }

        if ("charge_identifier".equals(logicalTable) && validColumns.contains("gl_maintenance_id")) {
            Long glMaintenanceId = asLong(row.get("gl_maintenance_id"));
            if (glMaintenanceId == null) {
                Long moduleTypeId = asLong(row.get("module_type_id"));
                Long resolved = getFirstGlMaintenanceIdForModule(moduleTypeId);
                if (resolved == null) {
                    throw new IllegalArgumentException("charge_identifier.gl_maintenance_id could not be resolved during import.");
                }
                row.put("gl_maintenance_id", resolved);
            }
        }

        if ("matching_rule_config".equals(logicalTable) && validColumns.contains("matching_config_id")) {
            Long matchingConfigId = asLong(row.get("matching_config_id"));
            if (matchingConfigId == null) {
                Long moduleTypeId = asLong(row.get("module_type_id"));
                if (moduleTypeId == null) {
                    throw new IllegalArgumentException("matching_rule_config.matching_config_id could not be resolved during import.");
                }
                // Shared identity model: matching_config.id == module_type.id
                row.put("matching_config_id", moduleTypeId);
            }
        }
    }

    private Long getFirstSubsidiaryId() {
        if (cachedFirstSubsidiaryId != null) {
            return cachedFirstSubsidiaryId;
        }
        String sql = "SELECT id FROM subsidiary ORDER BY id ASC LIMIT 1";
        List<Long> ids = jdbcTemplate.queryForList(sql, new MapSqlParameterSource(), Long.class);
        if (ids == null || ids.isEmpty()) {
            log.warn("No subsidiary found in target DB. module_type.subsidiary_id default cannot be set.");
            return null;
        }
        cachedFirstSubsidiaryId = ids.get(0);
        return cachedFirstSubsidiaryId;
    }

    private Long getFirstActiveCurrencyId() {
        if (cachedFirstActiveCurrencyId != null) {
            return cachedFirstActiveCurrencyId;
        }
        String sql = "SELECT id FROM currency WHERE status = true ORDER BY id ASC LIMIT 1";
        List<Long> ids = jdbcTemplate.queryForList(sql, new MapSqlParameterSource(), Long.class);
        if (ids == null || ids.isEmpty()) {
            log.warn("No active currency found in target DB. currency_id default cannot be set.");
            return null;
        }
        cachedFirstActiveCurrencyId = ids.get(0);
        return cachedFirstActiveCurrencyId;
    }

    private boolean currencyExists(Long currencyId) {
        if (currencyId == null) {
            return false;
        }
        String sql = "SELECT COUNT(1) FROM currency WHERE id = :id";
        Integer count = jdbcTemplate.queryForObject(sql, new MapSqlParameterSource("id", currencyId), Integer.class);
        return count != null && count > 0;
    }

    private Long getFirstMatchingConfigIdForModule(Long moduleTypeId) {
        if (moduleTypeId != null && cachedFirstMatchingConfigByModuleId.containsKey(moduleTypeId)) {
            return cachedFirstMatchingConfigByModuleId.get(moduleTypeId);
        }

        if (moduleTypeId != null) {
            // Shared-id schema: matching_config.id == module_type.id
            String byModuleSql = "SELECT id FROM matching_config WHERE id = :moduleTypeId ORDER BY id ASC LIMIT 1";
            List<Long> ids = jdbcTemplate.queryForList(byModuleSql, new MapSqlParameterSource("moduleTypeId", moduleTypeId), Long.class);
            if (ids != null && !ids.isEmpty()) {
                cachedFirstMatchingConfigByModuleId.put(moduleTypeId, ids.get(0));
                return ids.get(0);
            }
        }

        if (cachedFirstMatchingConfigAny != null) {
            return cachedFirstMatchingConfigAny;
        }
        String anySql = "SELECT id FROM matching_config ORDER BY id ASC LIMIT 1";
        List<Long> anyIds = jdbcTemplate.queryForList(anySql, new MapSqlParameterSource(), Long.class);
        if (anyIds == null || anyIds.isEmpty()) {
            return null;
        }
        cachedFirstMatchingConfigAny = anyIds.get(0);
        return cachedFirstMatchingConfigAny;
    }

    private Long getFirstGlMaintenanceIdForModule(Long moduleTypeId) {
        if (moduleTypeId != null) {
            String byModuleSql = "SELECT id FROM gl_maintenance WHERE module_type_id = :moduleTypeId ORDER BY id ASC LIMIT 1";
            List<Long> ids = jdbcTemplate.queryForList(byModuleSql, new MapSqlParameterSource("moduleTypeId", moduleTypeId), Long.class);
            if (ids != null && !ids.isEmpty()) {
                return ids.get(0);
            }
        }
        String anySql = "SELECT id FROM gl_maintenance ORDER BY id ASC LIMIT 1";
        List<Long> anyIds = jdbcTemplate.queryForList(anySql, new MapSqlParameterSource(), Long.class);
        if (anyIds == null || anyIds.isEmpty()) {
            return null;
        }
        return anyIds.get(0);
    }


    private void applyResolvedForeignKeysFromRefs(Map<String, Object> row, Map<String, Map<Long, Long>> idMappings) {
        List<String> keys = new ArrayList<>(row.keySet());
        Set<String> resolvedColumns = new HashSet<>();
        for (String key : keys) {
            if (!key.startsWith("__ref_")) {
                continue;
            }
            String fkColumn = key.substring("__ref_".length());
            RefToken token = parseRefToken(Objects.toString(row.get(key), null));
            row.remove(key);
            if (token == null) {
                row.put(fkColumn, null);
                continue;
            }
            Map<Long, Long> tableMap = idMappings.get(token.table());
            if (tableMap == null) {
                throw new IllegalArgumentException(
                        "Unresolved parent reference for " + key + ": no mapping exists yet for table '" + token.table() + "'."
                );
            }
            Long mappedId = tableMap.get(token.oldId());
            if (mappedId == null) {
                throw new IllegalArgumentException(
                        "Unresolved parent reference for " + key + ": source id " + token.oldId() + " in table '" + token.table() + "' was not inserted."
                );
            }
            row.put(fkColumn, mappedId);
            resolvedColumns.add(fkColumn);
        }
        if (!resolvedColumns.isEmpty()) {
            row.put("__resolved_fk_columns", resolvedColumns);
        }
    }

    private void remapIfPresent(Map<String, Object> row, String column, Map<Long, Long> mapping) {
        if (mapping == null || !row.containsKey(column)) {
            return;
        }
        if (isResolvedFkColumn(row, column)) {
            return;
        }
        Long oldValue = asLong(row.get(column));
        if (oldValue == null) {
            return;
        }
        if (mapping.containsKey(oldValue)) {
            row.put(column, mapping.get(oldValue));
        }
    }

    private void remapIfPresentOrNull(Map<String, Object> row, String column, Map<Long, Long> mapping) {
        if (!row.containsKey(column)) {
            return;
        }
        if (isResolvedFkColumn(row, column)) {
            return;
        }
        Long oldValue = asLong(row.get(column));
        if (oldValue == null) {
            row.put(column, null);
            return;
        }
        if (mapping != null && mapping.containsKey(oldValue)) {
            row.put(column, mapping.get(oldValue));
            return;
        }
        row.put(column, null);
        log.warn("No FK mapping found for column {} with source id {}. Setting null.", column, oldValue);
    }

    private boolean isResolvedFkColumn(Map<String, Object> row, String column) {
        Object marker = row.get("__resolved_fk_columns");
        if (!(marker instanceof Set<?> set)) {
            return false;
        }
        return set.contains(column);
    }

    private Long insertRow(String tableName, Map<String, Object> data, boolean hasIdColumn) {
        Map<String, Object> sanitizedData = sanitizeRowForInsert(tableName, data);
        Map<String, String> columnTypes = getTableColumnTypes(tableName);
        List<String> columns = new ArrayList<>(sanitizedData.keySet());
        List<String> placeholders = columns.stream()
                .map(col -> placeholderForColumn(col, columnTypes.get(col)))
                .toList();

        String sql = "INSERT INTO " + tableName + " (" + String.join(", ", columns) + ") VALUES (" + String.join(", ", placeholders) + ")";
        MapSqlParameterSource params = new MapSqlParameterSource(sanitizedData);

        if (hasIdColumn) {
            return jdbcTemplate.queryForObject(sql + " RETURNING id", params, Long.class);
        }

        jdbcTemplate.update(sql, params);
        return null;
    }

    private String placeholderForColumn(String column, String dataType) {
        String base = ":" + column;
        if (dataType == null) {
            return base;
        }
        String normalized = dataType.toLowerCase(Locale.ROOT);
        if ("json".equals(normalized) || "jsonb".equals(normalized)) {
            return "CAST(" + base + " AS " + normalized + ")";
        }
        return base;
    }

    private boolean isReferenceNameTable(String logicalTable) {
        return "subsidiary".equals(logicalTable) || "currency".equals(logicalTable);
    }

    private Long findOrInsertByName(String logicalTable, String physicalTable, Map<String, Object> data, boolean hasIdColumn) {
        String nameColumn = "subsidiary".equals(logicalTable) ? "subsidiary_name" : "currency_name";
        Object nameObj = data.get(nameColumn);
        if (nameObj == null || nameObj.toString().trim().isEmpty()) {
            throw new IllegalArgumentException(logicalTable + "." + nameColumn + " is required for import");
        }
        String name = nameObj.toString().trim();
        String lookupSql = "SELECT id FROM " + physicalTable + " WHERE lower(" + nameColumn + ") = lower(:name) ORDER BY id ASC LIMIT 1";
        List<Long> existing = jdbcTemplate.queryForList(lookupSql, new MapSqlParameterSource("name", name), Long.class);
        if (existing != null && !existing.isEmpty()) {
            return existing.get(0);
        }
        return insertRow(physicalTable, data, hasIdColumn);
    }

    private Map<String, Object> sanitizeRowForInsert(String tableName, Map<String, Object> data) {
        Map<String, Object> sanitized = new LinkedHashMap<>();
        Map<String, String> columnTypes = getTableColumnTypes(tableName);
        for (Map.Entry<String, Object> entry : data.entrySet()) {
            Object value = entry.getValue();
            String dataType = columnTypes.get(entry.getKey());
            if (isJsonColumn(dataType)) {
                sanitized.put(entry.getKey(), normalizeJsonColumnValue(value, entry.getKey()));
                continue;
            }
            if (value instanceof String text) {
                if (isDelimiterColumn(entry.getKey())) {
                    String normalizedDelimiter = normalizeDelimiterValue(text);
                    sanitized.put(entry.getKey(), normalizedDelimiter);
                    continue;
                }
                String trimmed = text.trim();
                if (trimmed.isEmpty() || "null".equalsIgnoreCase(trimmed)) {
                    sanitized.put(entry.getKey(), null);
                    continue;
                }
                sanitized.put(entry.getKey(), coerceStringByColumnType(trimmed, entry.getKey(), dataType));
                continue;
            }
            sanitized.put(entry.getKey(), value);
        }
        return sanitized;
    }

    private boolean isDelimiterColumn(String columnName) {
        return "delimiter".equals(columnName) || "custom_delimiter".equals(columnName);
    }

    private String normalizeDelimiterValue(String raw) {
        if (raw == null) {
            return null;
        }
        if ("null".equalsIgnoreCase(raw.trim())) {
            return null;
        }

        // Preserve control delimiters (e.g. unit separator) that trim() would erase.
        if ("\\u001f".equals(raw)) {
            return String.valueOf('\u001f');
        }
        if ("\\u001e".equals(raw)) {
            return String.valueOf('\u001e');
        }
        return raw;
    }

    private Object normalizeJsonColumnValue(Object value, String columnName) {
        if (value == null) {
            return null;
        }
        if (value instanceof String text) {
            String trimmed = text.trim();
            if (trimmed.isEmpty() || "null".equalsIgnoreCase(trimmed)) {
                return null;
            }
            return trimmed;
        }
        if (value instanceof Map<?, ?> map) {
            if (map.containsKey("type") && map.containsKey("value")) {
                Object inner = map.get("value");
                if (inner == null) {
                    return null;
                }
                if (inner instanceof String innerText) {
                    String trimmed = innerText.trim();
                    return trimmed.isEmpty() ? null : trimmed;
                }
                return toJson(inner, columnName);
            }
            return toJson(map, columnName);
        }
        if (value instanceof Collection<?> collection) {
            return toJson(collection, columnName);
        }
        // Defensive handling when source JDBC value is PGobject.
        if ("org.postgresql.util.PGobject".equals(value.getClass().getName())) {
            try {
                Object raw = value.getClass().getMethod("getValue").invoke(value);
                if (raw == null) {
                    return null;
                }
                String text = String.valueOf(raw).trim();
                return text.isEmpty() ? null : text;
            } catch (Exception ignored) {
                return String.valueOf(value);
            }
        }
        return toJson(value, columnName);
    }

    private boolean isJsonColumn(String dataType) {
        if (dataType == null) {
            return false;
        }
        String normalized = dataType.toLowerCase(Locale.ROOT);
        return normalized.contains("json");
    }

    private String toJson(Object value, String columnName) {
        try {
            return OBJECT_MAPPER.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Failed to serialize JSON value for column " + columnName, e);
        }
    }

    private void sanitizeExportTables(Map<String, List<Map<String, Object>>> tables) {
        for (Map.Entry<String, List<Map<String, Object>>> entry : tables.entrySet()) {
            String logicalTable = entry.getKey();
            List<Map<String, Object>> rows = entry.getValue();
            if (rows == null) {
                continue;
            }
            for (Map<String, Object> row : rows) {
                sanitizeExportRow(logicalTable, row);
            }
        }
    }

    private void sanitizeExportRow(String logicalTable, Map<String, Object> row) {
        Long id = asLong(row.get("id"));
        if (id != null) {
            row.put("__row_ref", logicalTable + ":" + id);

            if ("gfr_trantype_filters".equals(logicalTable)
                    || "reference_pipelines".equals(logicalTable)
                    || "balance_config".equals(logicalTable)) {

                row.put("__ref_filetype_config_id", "gfr_filetypes_config:" + id);
            }
        }

        row.remove("id");

        if ("matching_config".equals(logicalTable)) {
            row.remove("module_type_id");
        }

        List<String> keys = new ArrayList<>(row.keySet());

        for (String key : keys) {
            if (!key.endsWith("_id")) {
                continue;
            }

            if ("matching_config".equals(logicalTable)
                    && "module_type_id".equals(key)) {
                row.remove(key);
                continue;
            }

            String fkTarget = fkTargetTableForColumn(key);
            if (fkTarget == null) {
                continue;
            }

            if ("source_location".equals(logicalTable)
                    && "recon_file_config_id".equals(key)) {
                fkTarget = "file_config";
            }

            Object rawValue = row.get(key);
            Long fkId = asLong(rawValue);

            if (fkId != null) {
                row.put("__ref_" + key, fkTarget + ":" + fkId);
            }

            row.remove(key);
        }
    }

    private void stripAuditFields(Map<String, Object> row) {
        row.keySet().removeIf(this::isAuditColumn);
    }

    private boolean isAuditColumn(String key) {
        if (key == null) {
            return false;
        }
        String normalized = key.toLowerCase(Locale.ROOT);
        return normalized.equals("created_at")
                || normalized.equals("updated_at")
                || normalized.equals("deleted_at")
                || normalized.equals("created_by")
                || normalized.equals("updated_by")
                || normalized.equals("deleted_by")
                || normalized.equals("approved_by")
                || normalized.equals("approved_at")
                || normalized.equals("modified_by")
                || normalized.equals("modified_at");
    }

    private String fkTargetTableForColumn(String column) {
        return switch (column) {
            case "subsidiary_id" -> "subsidiary";
            case "currency_id" -> "currency";
            case "module_type_id" -> "module_type";
            case "session_id" -> "module_sessions";
            case "gl_maintenance_id" -> "gl_maintenance";
            case "file_config_id" -> "file_config";
            case "recon_file_config_id" -> "recon_file_config";
            case "matching_config_id" -> "matching_config";
            case "matching_rule_config_id" -> "matching_rule_config";
            case "duplicate_key_id" -> "duplicate_keys_identifiers";
            case "products_config_id" -> "gfr_products_config";
            case "recontype_id" -> "gfr_recontypes_config";
            case "filetype_config_id" -> "gfr_filetypes_config";
            case "trantype_filter_id" -> "gfr_trantype_filters";
            case "pipeline_id" -> "reference_pipelines";
            case "rule_id" -> "reference_rules";
            case "opening_balance_rule_id", "closing_balance_rule_id", "balance_rule_id" -> "balance_rule";
            case "recon_status_id" -> "recon_statuses";
            default -> null;
        };
    }

    private RefToken parseRefToken(String token) {
        if (token == null || token.isBlank() || !token.contains(":")) {
            return null;
        }
        String[] parts = token.split(":", 2);
        if (parts.length != 2) {
            return null;
        }
        try {
            return new RefToken(parts[0], Long.parseLong(parts[1]));
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private record RefToken(String table, Long oldId) {}

    private Map<String, String> getTableColumnTypes(String tableName) {
        if (tableColumnTypeCache.containsKey(tableName)) {
            return tableColumnTypeCache.get(tableName);
        }
        String sql = """
                SELECT column_name, data_type
                FROM information_schema.columns
                WHERE table_schema = 'public' AND table_name = :tableName
                """;
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql, new MapSqlParameterSource("tableName", tableName));
        Map<String, String> types = new HashMap<>();
        for (Map<String, Object> row : rows) {
            String name = Objects.toString(row.get("column_name"), null);
            String dataType = Objects.toString(row.get("data_type"), null);
            if (name != null && dataType != null) {
                types.put(name, dataType);
            }
        }
        tableColumnTypeCache.put(tableName, types);
        return types;
    }

    private Object coerceStringByColumnType(String raw, String columnName, String dataType) {
        try {
            if ("date".equalsIgnoreCase(dataType)) {
                if (raw.length() >= 10) {
                    return java.sql.Date.valueOf(raw.substring(0, 10));
                }
                return java.sql.Date.valueOf(raw);
            }
            if ("timestamp without time zone".equalsIgnoreCase(dataType)
                    || "timestamp with time zone".equalsIgnoreCase(dataType)) {
                return parseTimestampValue(raw);
            }
        } catch (Exception e) {
            log.warn("Could not coerce value for column {} (type {}): '{}'. Using raw string.", columnName, dataType, raw);
        }
        return raw;
    }

    private Timestamp parseTimestampValue(String raw) {
        try {
            return Timestamp.valueOf(LocalDateTime.parse(raw));
        } catch (DateTimeParseException ignored) {
        }
        try {
            return Timestamp.from(OffsetDateTime.parse(raw).toInstant());
        } catch (DateTimeParseException ignored) {
        }
        if (raw.length() >= 19) {
            return Timestamp.valueOf(raw.substring(0, 19).replace('T', ' '));
        }
        if (raw.length() >= 10) {
            LocalDate date = LocalDate.parse(raw.substring(0, 10));
            return Timestamp.valueOf(date.atStartOfDay());
        }
        return Timestamp.valueOf(LocalDateTime.parse(raw));
    }

    private Set<String> getTableColumns(String tableName) {
        String sql = """
                SELECT column_name
                FROM information_schema.columns
                WHERE table_schema = 'public' AND table_name = :tableName
                """;
        List<String> columns = jdbcTemplate.queryForList(sql,
                new MapSqlParameterSource("tableName", tableName),
                String.class);
        return new HashSet<>(columns);
    }

    private Map<String, Object> asMap(Object value) {
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> out = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                out.put(String.valueOf(entry.getKey()), entry.getValue());
            }
            return out;
        }
        return null;
    }

    private List<Map<String, Object>> asRows(Object value) {
        if (!(value instanceof List<?> list)) {
            return Collections.emptyList();
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Object item : list) {
            Map<String, Object> map = asMap(item);
            if (map != null) {
                rows.add(map);
            }
        }
        return rows;
    }

    private Long asLong(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number n) {
            return n.longValue();
        }
        try {
            return Long.parseLong(value.toString());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private boolean asBoolean(Object value) {
        if (value instanceof Boolean b) {
            return b;
        }
        return value != null && Boolean.parseBoolean(value.toString());
    }

    private List<Map<String, Object>> selectByModuleType(String table, Long moduleTypeId, String... fallbacks) {
        try {
            String resolved = resolveTableName(table, fallbacks);
            if (!hasColumn(resolved, "module_type_id")) {
                return Collections.emptyList();
            }

            return jdbcTemplate.queryForList(
                    "SELECT * FROM " + resolved + " WHERE module_type_id = :moduleTypeId",
                    new MapSqlParameterSource("moduleTypeId", moduleTypeId)
            );
        } catch (IllegalStateException ex) {
            log.warn("Skipping table {} - not found", table);
            return Collections.emptyList();
        }
    }

    private int deleteByModuleType(String table, Long moduleTypeId, String... fallbacks) {
        if (moduleTypeId == null) {
            return 0;
        }
        try {
            String resolved = resolveTableName(table, fallbacks);
            if (!hasColumn(resolved, "module_type_id")) {
                return 0;
            }
            return jdbcTemplate.update(
                    "DELETE FROM " + resolved + " WHERE module_type_id = :moduleTypeId",
                    new MapSqlParameterSource("moduleTypeId", moduleTypeId)
            );
        } catch (IllegalStateException ex) {
            log.warn("Skipping table {} - not found", table);
            return 0;
        }
    }

    private int deleteByForeignKeyIn(String table, String fkColumn, List<Long> ids, String... fallbacks) {
        if (ids == null || ids.isEmpty()) {
            return 0;
        }
        try {
            String resolved = resolveTableName(table, fallbacks);
            if (!hasColumn(resolved, fkColumn)) {
                return 0;
            }
            return jdbcTemplate.update(
                    "DELETE FROM " + resolved + " WHERE " + fkColumn + " IN (:ids)",
                    new MapSqlParameterSource("ids", ids)
            );
        } catch (IllegalStateException ex) {
            log.warn("Skipping table {} - not found", table);
            return 0;
        }
    }

    private int deleteByIdIn(String table, List<Long> ids, String... fallbacks) {
        if (ids == null || ids.isEmpty()) {
            return 0;
        }
        try {
            String resolved = resolveTableName(table, fallbacks);
            if (!hasColumn(resolved, "id")) {
                return 0;
            }
            return jdbcTemplate.update(
                    "DELETE FROM " + resolved + " WHERE id IN (:ids)",
                    new MapSqlParameterSource("ids", ids)
            );
        } catch (IllegalStateException ex) {
            log.warn("Skipping table {} - not found", table);
            return 0;
        }
    }

    private List<Map<String, Object>> selectByForeignKeyIn(String table, String fkColumn, List<Long> ids, String... fallbacks) {
        if (ids == null || ids.isEmpty()) {
            return Collections.emptyList();
        }

        try {
            String resolved = resolveTableName(table, fallbacks);
            if (!hasColumn(resolved, fkColumn)) {
                return Collections.emptyList();
            }

            return jdbcTemplate.queryForList(
                    "SELECT * FROM " + resolved + " WHERE " + fkColumn + " IN (:ids)",
                    new MapSqlParameterSource("ids", ids)
            );
        } catch (IllegalStateException ex) {
            log.warn("Skipping table {} - not found", table);
            return Collections.emptyList();
        }
    }

    private List<Map<String, Object>> selectByIdIn(String table, List<Long> ids, String... fallbacks) {
        if (ids == null || ids.isEmpty()) {
            return Collections.emptyList();
        }
        try {
            String resolved = resolveTableName(table, fallbacks);
            if (!hasColumn(resolved, "id")) {
                return Collections.emptyList();
            }
            return jdbcTemplate.queryForList(
                    "SELECT * FROM " + resolved + " WHERE id IN (:ids)",
                    new MapSqlParameterSource("ids", ids)
            );
        } catch (IllegalStateException ex) {
            log.warn("Skipping table {} - not found", table);
            return Collections.emptyList();
        }
    }

    private List<Map<String, Object>> selectByPrimaryId(String table, Long idValue, String... fallbacks) {
        if (idValue == null) {
            return Collections.emptyList();
        }
        try {
            String resolved = resolveTableName(table, fallbacks);
            if (!hasColumn(resolved, "id")) {
                return Collections.emptyList();
            }
            return jdbcTemplate.queryForList(
                    "SELECT * FROM " + resolved + " WHERE id = :idValue",
                    new MapSqlParameterSource("idValue", idValue)
            );
        } catch (IllegalStateException ex) {
            log.warn("Skipping table {} - not found", table);
            return Collections.emptyList();
        }
    }

    private List<Map<String, Object>> selectMatchingConfigRows(Long moduleTypeId) {
        // matching_config uses shared identity with module_type in this schema.
        return selectByPrimaryId("matching_config", moduleTypeId);
    }

    private List<Long> extractIds(List<Map<String, Object>> rows) {
        List<Long> ids = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Object value = row.get("id");
            if (value instanceof Number n) {
                ids.add(n.longValue());
            }
        }
        return ids;
    }

    private List<Long> extractDistinctFkIds(List<Map<String, Object>> rows, String column) {
        if (rows == null || rows.isEmpty()) {
            return Collections.emptyList();
        }
        LinkedHashSet<Long> ids = new LinkedHashSet<>();
        for (Map<String, Object> row : rows) {
            Long id = asLong(row.get(column));
            if (id != null) {
                ids.add(id);
            }
        }
        return new ArrayList<>(ids);
    }

    private String resolveTableName(String preferred, String... fallbacks) {
        List<String> candidates = new ArrayList<>();
        candidates.add(preferred);
        candidates.addAll(Arrays.asList(fallbacks));

        for (String candidate : candidates) {
            if (tableExists(candidate)) {
                return candidate;
            }
        }

        throw new IllegalStateException("None of the candidate tables exist: " + candidates);
    }

    private boolean tableExists(String tableName) {
        String sql = """
                SELECT EXISTS (
                  SELECT 1
                  FROM information_schema.tables
                  WHERE table_schema = 'public' AND table_name = :tableName
                )
                """;

        Boolean exists = jdbcTemplate.queryForObject(sql,
                new MapSqlParameterSource("tableName", tableName),
                Boolean.class);
        return Boolean.TRUE.equals(exists);
    }

    private boolean hasColumn(String tableName, String columnName) {
        String sql = """
                SELECT EXISTS (
                  SELECT 1
                  FROM information_schema.columns
                  WHERE table_schema = 'public'
                    AND table_name = :tableName
                    AND column_name = :columnName
                )
                """;

        Boolean exists = jdbcTemplate.queryForObject(sql,
                new MapSqlParameterSource()
                        .addValue("tableName", tableName)
                        .addValue("columnName", columnName),
                Boolean.class);
        return Boolean.TRUE.equals(exists);
    }
}
