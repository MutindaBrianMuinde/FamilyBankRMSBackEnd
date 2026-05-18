package co.ke.emtechhousee.emtr.ModuleExport;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class ModuleFullExportService {

    private final NamedParameterJdbcTemplate jdbcTemplate;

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

        String moduleName = Objects.toString(moduleRows.get(0).get("module_name"), "UNKNOWN");

        LinkedHashMap<String, List<Map<String, Object>>> tables = new LinkedHashMap<>();
        tables.put("module_type", moduleRows);

        List<Map<String, Object>> glRows = selectByModuleType("gl_maintenance", moduleTypeId);
        tables.put("gl_maintenance", glRows);

        List<Map<String, Object>> sessionRows = selectByModuleType("module_sessions", moduleTypeId);
        tables.put("module_sessions", sessionRows);

        List<Map<String, Object>> matchingConfigRows = selectByModuleType("matching_config", moduleTypeId);
        tables.put("matching_config", matchingConfigRows);

        List<Map<String, Object>> reconStatusRows = selectByModuleType("recon_statuses", moduleTypeId);
        tables.put("recon_statuses", reconStatusRows);

        List<Map<String, Object>> summaryConfigRows = selectByModuleType("summary_config", moduleTypeId);
        tables.put("summary_config", summaryConfigRows);

        List<Map<String, Object>> gfrProductConfigRows = selectByModuleType("gfr_products_config", moduleTypeId);
        tables.put("gfr_products_config", gfrProductConfigRows);

        List<Map<String, Object>> preprocessingRows = selectByModuleType("preprocessing_configurations", moduleTypeId);
        tables.put("preprocessing_configurations", preprocessingRows);

        List<Map<String, Object>> chargeIdentifierRows = selectByModuleType("charge_identifier", moduleTypeId);
        tables.put("charge_identifier", chargeIdentifierRows);

        List<Map<String, Object>> httumConfigRows = selectByModuleType("httum_config", moduleTypeId);
        tables.put("httum_config", httumConfigRows);

        List<Map<String, Object>> rollbackRequestRows = selectByModuleType("global_rollback_requests", moduleTypeId);
        tables.put("global_rollback_requests", rollbackRequestRows);

        List<Map<String, Object>> branchRows = selectByModuleType("branches", moduleTypeId);
        tables.put("branches", branchRows);

        List<Map<String, Object>> settlementRows = selectByModuleType("settlements", moduleTypeId);
        tables.put("settlements", settlementRows);

        List<Map<String, Object>> dailySettlementRows = selectByModuleType("sett_daily_summary", moduleTypeId);
        tables.put("sett_daily_summary", dailySettlementRows);

        List<Map<String, Object>> ratesConfigRows = selectByModuleType("rates_configs", moduleTypeId);
        tables.put("rates_configs", ratesConfigRows);

        List<Map<String, Object>> rateMaintenanceRows = selectByModuleType("rate_maintenance", moduleTypeId);
        tables.put("rate_maintenance", rateMaintenanceRows);

        List<Map<String, Object>> settlementGlConfigRows = selectByModuleType("settlement_gl_configs", moduleTypeId);
        tables.put("settlement_gl_configs", settlementGlConfigRows);

        List<Map<String, Object>> floatBranchConfigRows = selectByModuleType("float_branch_config", moduleTypeId);
        tables.put("float_branch_config", floatBranchConfigRows);

        List<Map<String, Object>> floatReconRows = selectByModuleType("float_recon_record", moduleTypeId);
        tables.put("float_recon_record", floatReconRows);

        List<Map<String, Object>> floatCoreRows = selectByModuleType("float_core_record", moduleTypeId);
        tables.put("float_core_record", floatCoreRows);

        List<Map<String, Object>> floatTpRows = selectByModuleType("float_tp_record", moduleTypeId);
        tables.put("float_tp_record", floatTpRows);

        List<Map<String, Object>> serialTrackerRows = selectByModuleType("serialtracker", moduleTypeId, "serial_tracker");
        tables.put("serialtracker", serialTrackerRows);

        List<Map<String, Object>> transactionPreferenceRows = selectByModuleType("transactionpreference", moduleTypeId, "transaction_preference");
        tables.put("transactionpreference", transactionPreferenceRows);

        List<Map<String, Object>> policyModuleRows = selectByModuleType("policymodule", moduleTypeId, "policy_module");
        tables.put("policymodule", policyModuleRows);

        // Indirect children via gl_maintenance
        List<Long> glIds = extractIds(glRows);
        tables.put("file_config", selectByForeignKeyIn("file_config", "gl_maintenance_id", glIds));
        tables.put("reconfileconfig", selectByForeignKeyIn("reconfileconfig", "gl_maintenance_id", glIds, "recon_file_config"));
        tables.put("manual_match_requests", selectByForeignKeyIn("manual_match_requests", "gl_maintenance_id", glIds));
        tables.put("matches_variance_tracker", selectByForeignKeyIn("matches_variance_tracker", "gl_maintenance_id", glIds));
        tables.put("outstandingvariancetracker", selectByForeignKeyIn("outstandingvariancetracker", "gl_maintenance_id", glIds, "outstanding_variance_tracker"));
        tables.put("variance_calculations", selectByForeignKeyIn("variance_calculations", "gl_maintenance_id", glIds));

        // Indirect children via matching_config
        List<Long> matchingConfigIds = extractIds(matchingConfigRows);
        tables.put("matching_rule_config", selectByForeignKeyIn("matching_rule_config", "matching_config_id", matchingConfigIds));
        tables.put("duplicate_keys_identifiers", selectByForeignKeyIn("duplicate_keys_identifiers", "matching_config_id", matchingConfigIds));
        tables.put("transaction_pair_identifier", selectByForeignKeyIn("transaction_pair_identifier", "matching_config_id", matchingConfigIds));

        // Direct module-related GL balances if table has module_type_id
        tables.put("gl_balance", selectByModuleType("gl_balance", moduleTypeId, "glbalance"));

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
