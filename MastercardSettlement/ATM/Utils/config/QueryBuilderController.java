package co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.ATM.Utils.config;

import co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.ATM.Utils.config.dto.ConditionDto;
import co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.ATM.Utils.config.dto.GlConfigDto;
import co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.ATM.Utils.config.dto.QueryComponentDto;
import co.ke.emtechhousee.emtr.DTO.EntityResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.util.*;

/**
 * REST Controller for Dynamic Query Builder.
 * Implements all endpoints from QUERY_BUILDER_GUIDE.md
 */
@RestController
@RequestMapping("/api/v1/mastercard/query-builder")
@CrossOrigin(origins = "*")
@Slf4j
public class QueryBuilderController {

    @Autowired private ConfigurationManagementService configService;
    @Autowired private ReportLineConfigRepository reportRepo;
    @Autowired private McQueryComponentRepository componentRepo;
    @Autowired private McQueryTemplateRepository templateRepo;
    @Autowired private QueryBuilderService queryBuilderService;
    @Autowired private DynamicAnalyticsService analyticsService;
    @Autowired private DynamicExcelWriter excelWriter;
    @Autowired private com.fasterxml.jackson.databind.ObjectMapper objectMapper;


    // ==================== GL Configuration Management ====================

    @PostMapping("/gl-config")
    public ResponseEntity<EntityResponse<?>> createGlConfig(@RequestBody GlConfigDto dto) {
        try {
            ReportLineConfig cfg = mapDtoToEntity(dto);
            return ResponseEntity.ok(configService.createReportLine(cfg));
        } catch (Exception e) {
            log.error("Error creating GL config: {}", e.getMessage(), e);
            return ResponseEntity.badRequest().body(EntityResponse.builder()
                    .statusCode(400).message("Failed to create GL config: " + e.getMessage()).build());
        }
    }

    @PutMapping("/gl-config/{id}")
    public ResponseEntity<EntityResponse<?>> updateGlConfig(@PathVariable Long id, @RequestBody GlConfigDto dto) {
        try {
            Optional<ReportLineConfig> opt = reportRepo.findById(id);
            if (opt.isEmpty()) return ResponseEntity.notFound().build();
            ReportLineConfig existing = opt.get();
            applyDtoToEntity(existing, dto);
            return ResponseEntity.ok(configService.updateReportLine(id, existing));
        } catch (Exception e) {
            log.error("Error updating GL config: {}", e.getMessage(), e);
            return ResponseEntity.badRequest().body(EntityResponse.builder()
                    .statusCode(400).message("Failed to update GL config: " + e.getMessage()).build());
        }
    }

    @GetMapping("/gl-config")
    public ResponseEntity<EntityResponse<?>> getAllGlConfigs() {
        return ResponseEntity.ok(configService.getAllReportLines());
    }

    @GetMapping("/gl-config/{id}")
    public ResponseEntity<ReportLineConfig> getGlConfig(@PathVariable Long id) {
        return reportRepo.findById(id)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping("/gl-config/country/{countryCode}")
    public ResponseEntity<EntityResponse<?>> getGlConfigsByCountry(@PathVariable String countryCode) {
        return ResponseEntity.ok(configService.getReportLinesByCountry(countryCode));
    }

    @DeleteMapping("/gl-config/{id}")
    public ResponseEntity<EntityResponse<?>> deleteGlConfig(@PathVariable Long id) {
        return ResponseEntity.ok(configService.deleteReportLine(id));
    }

    @GetMapping("/gl-config/{id}/execute/{reconDate}")
    public ResponseEntity<Map<String, Object>> executeGlConfig(@PathVariable Long id, @PathVariable String reconDate) {
        try {
            Optional<ReportLineConfig> opt = reportRepo.findById(id);
            if (opt.isEmpty()) return ResponseEntity.notFound().build();
            ReportLineConfig cfg = opt.get();

            BigDecimal internationalAmount = null;
            BigDecimal localAmount = null;
            BigDecimal rate = null;

            // Execute international/main query (from queryTemplate or sqlQuery)
            String intlSql = cfg.getEffectiveSqlQuery();
            if (intlSql != null && !intlSql.isBlank()) {
                internationalAmount = analyticsService.executeSqlString(intlSql, reconDate);
            }

            // Execute local query if available (from localQueryTemplate or localAmountSql)
            String localSql = cfg.getEffectiveLocalAmountSql();
            if (localSql != null && !localSql.isBlank()) {
                localAmount = analyticsService.executeSqlString(localSql, reconDate);
            }

            // Calculate rate if both amounts are available and calculateRate is true
            if (Boolean.TRUE.equals(cfg.getCalculateRate())) {
                if (internationalAmount != null && localAmount != null &&
                    internationalAmount.compareTo(BigDecimal.ZERO) != 0) {
                    rate = localAmount.divide(internationalAmount, 4, java.math.RoundingMode.HALF_UP);
                }
            }

            Map<String, Object> result = new HashMap<>();
            result.put("lineCode", cfg.getLineCode());
            result.put("internationalAmount", internationalAmount);
            result.put("localAmount", localAmount);
            result.put("rate", rate);
            result.put("entryType", cfg.getEntryType() != null ? cfg.getEntryType().name() : null);
            result.put("glNumber", cfg.getGlNumber());
            result.put("currencyCode", cfg.getCurrencyCode());
            result.put("localCurrencyCode", cfg.getLocalCurrencyCode());
            result.put("internationalCurrencyCode", cfg.getInternationalCurrencyCode());
            result.put("hasLocalCurrency", cfg.getHasLocalCurrency());
            result.put("hasInternationalCurrency", cfg.getHasInternationalCurrency());
            result.put("calculateRate", cfg.getCalculateRate());

            return ResponseEntity.ok(result);
        } catch (Exception e) {
            log.error("Error executing GL config: {}", e.getMessage(), e);
            return ResponseEntity.internalServerError().build();
        }
    }

    @PostMapping("/gl-config/preview-sql")
    public ResponseEntity<Map<String, String>> previewSql(@RequestBody GlConfigDto dto) {
        try {
            String intlSql = null;
            String localSql = null;

            if (dto.getInternationalCurrencyQueries() != null && !dto.getInternationalCurrencyQueries().isEmpty()) {
                intlSql = buildSqlFromComponents(dto.getInternationalCurrencyQueries());
            }
            if (dto.getLocalCurrencyQueries() != null && !dto.getLocalCurrencyQueries().isEmpty()) {
                localSql = buildSqlFromComponents(dto.getLocalCurrencyQueries());
            }

            Map<String, String> result = new HashMap<>();
            result.put("internationalSql", intlSql != null ? intlSql : "");
            result.put("localSql", localSql != null ? localSql : "");
            return ResponseEntity.ok(result);
        } catch (Exception e) {
            log.error("Error previewing SQL: {}", e.getMessage(), e);
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    // ==================== Table Metadata ====================

    @GetMapping("/tables")
    public ResponseEntity<List<String>> getTables() {
        return ResponseEntity.ok(queryBuilderService.getAvailableTables());
    }

    @GetMapping("/tables/{tableName}")
    public ResponseEntity<Map<String, Object>> getTableMetadata(@PathVariable String tableName) {
        Map<String, List<String>> allColumns = queryBuilderService.getTableColumns();
        List<String> columns = allColumns.getOrDefault(tableName, Collections.emptyList());

        Map<String, Object> result = new HashMap<>();
        result.put("tableName", tableName);
        result.put("columns", columns);
        result.put("numericColumns", columns); // For now, treat all as potentially numeric
        return ResponseEntity.ok(result);
    }

    @GetMapping("/tables/{tableName}/columns")
    public ResponseEntity<List<String>> getTableColumns(@PathVariable String tableName) {
        Map<String, List<String>> allColumns = queryBuilderService.getTableColumns();
        return ResponseEntity.ok(allColumns.getOrDefault(tableName, Collections.emptyList()));
    }

    @GetMapping("/tables/{tableName}/numeric-columns")
    public ResponseEntity<List<String>> getNumericColumns(@PathVariable String tableName) {
        Map<String, List<String>> allColumns = queryBuilderService.getTableColumns();
        // Return all columns that are likely numeric (amounts, fees, etc.)
        List<String> cols = allColumns.getOrDefault(tableName, Collections.emptyList());
        List<String> numeric = cols.stream()
                .filter(c -> c.contains("amount") || c.contains("fee") || c.equals("ab") || c.equals("ad"))
                .toList();
        return ResponseEntity.ok(numeric.isEmpty() ? cols : numeric);
    }

    // ==================== Dropdown Options ====================

    @GetMapping("/options/aggregation-types")
    public ResponseEntity<List<String>> getAggregationTypes() {
        return ResponseEntity.ok(List.of("SUM", "COUNT", "AVG", "MAX", "MIN"));
    }

    @GetMapping("/options/condition-operators")
    public ResponseEntity<List<String>> getConditionOperators() {
        return ResponseEntity.ok(List.of(
                "EQUALS", "NOT_EQUALS", "GREATER_THAN", "LESS_THAN",
                "GREATER_THAN_OR_EQUALS", "LESS_THAN_OR_EQUALS",
                "LIKE", "IN", "NOT_IN", "IS_NULL", "IS_NOT_NULL", "BETWEEN"
        ));
    }

    @GetMapping("/options/combine-operators")
    public ResponseEntity<List<String>> getCombineOperators() {
        return ResponseEntity.ok(List.of("NONE", "ADD", "SUBTRACT", "MULTIPLY", "DIVIDE"));
    }

    @GetMapping("/options/entry-types")
    public ResponseEntity<List<String>> getEntryTypes() {
        return ResponseEntity.ok(Arrays.stream(ReportLineConfig.EntryType.values())
                .map(Enum::name).toList());
    }

    @GetMapping("/options/line-types")
    public ResponseEntity<List<String>> getLineTypes() {
        return ResponseEntity.ok(Arrays.stream(ReportLineConfig.ReportLineType.values())
                .map(Enum::name).toList());
    }

    // ==================== Report Generation ====================

    @GetMapping("/report/excel/{date}")
    public ResponseEntity<InputStreamResource> downloadPostingFile(@PathVariable String date) {
        try {
            ByteArrayInputStream stream = excelWriter.generatePostingFile(date);
            HttpHeaders headers = new HttpHeaders();
            headers.add("Content-Disposition", "attachment; filename=mastercard_posting_" + date + ".xlsx");
            return ResponseEntity.ok()
                    .headers(headers)
                    .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                    .body(new InputStreamResource(stream));
        } catch (Exception e) {
            log.error("Error generating posting file: {}", e.getMessage(), e);
            return ResponseEntity.internalServerError().build();
        }
    }

    @GetMapping("/report/excel/countries/{date}")
    public ResponseEntity<InputStreamResource> downloadCountryPostingFiles(@PathVariable String date) {
        try {
            ByteArrayInputStream stream = excelWriter.generateCountryPostingZip(date);
            HttpHeaders headers = new HttpHeaders();
            headers.add("Content-Disposition", "attachment; filename=mastercard_country_postings_" + date + ".zip");
            return ResponseEntity.ok()
                    .headers(headers)
                    .contentType(MediaType.parseMediaType("application/zip"))
                    .body(new InputStreamResource(stream));
        } catch (Exception e) {
            log.error("Error generating country posting files: {}", e.getMessage(), e);
            return ResponseEntity.internalServerError().build();
        }
    }

    // ==================== Mapping Helpers ====================

    private ReportLineConfig mapDtoToEntity(GlConfigDto dto) {
        ReportLineConfig cfg = new ReportLineConfig();
        cfg.setLineCode(dto.getLineCode() != null ? dto.getLineCode() : generateLineCode());
        cfg.setDisplayName(dto.getDisplayName());
        cfg.setGlNumber(dto.getGlNumber());
        cfg.setCountryCode(dto.getCountryCode());
        cfg.setPostingGl(dto.getPostingGl());
        cfg.setGroupName(dto.getGroupName());
        cfg.setDisplayOrder(dto.getDisplayOrder());
        cfg.setShowInReport(dto.getShowInReport() != null ? dto.getShowInReport() : true);
        cfg.setActive(dto.getActive() != null ? dto.getActive() : true);

        // Set currency flags and codes for dual currency support
        cfg.setHasLocalCurrency(Boolean.TRUE.equals(dto.getHasLocalCurrency()));
        cfg.setHasInternationalCurrency(Boolean.TRUE.equals(dto.getHasInternationalCurrency()));
        cfg.setLocalCurrencyCode(dto.getLocalCurrencyCode());
        cfg.setInternationalCurrencyCode(dto.getInternationalCurrencyCode());

        // Set main currency code: prefer international if provided, else local
        if (Boolean.TRUE.equals(dto.getHasInternationalCurrency()) && dto.getInternationalCurrencyCode() != null) {
            cfg.setCurrencyCode(dto.getInternationalCurrencyCode());
        } else if (Boolean.TRUE.equals(dto.getHasLocalCurrency()) && dto.getLocalCurrencyCode() != null) {
            cfg.setCurrencyCode(dto.getLocalCurrencyCode());
        }

        // Narration: prefix + {DATE}
        if (dto.getPostingNarrationPrefix() != null) {
            cfg.setPostingNarrationPattern(dto.getPostingNarrationPrefix() + " {DATE}");
        }

        // Entry type and line type
        if (dto.getEntryType() != null) {
            try { cfg.setEntryType(ReportLineConfig.EntryType.valueOf(dto.getEntryType())); } catch (Exception ignored) {}
        }
        if (dto.getLineType() != null) {
            try { cfg.setLineType(ReportLineConfig.ReportLineType.valueOf(dto.getLineType())); } catch (Exception ignored) {}
        }

        cfg.setCalculateRate(Boolean.TRUE.equals(dto.getCalculateRate()));

        // Build and save templates from query components
        if (dto.getInternationalCurrencyQueries() != null && !dto.getInternationalCurrencyQueries().isEmpty()) {
            McQueryTemplate intlTemplate = buildAndSaveTemplate(dto.getInternationalCurrencyQueries(), cfg.getLineCode(), "INT");
            if (intlTemplate != null) {
                cfg.setQueryTemplate(intlTemplate);
                cfg.setSqlQuery(intlTemplate.getGeneratedSql());
            }
        }

        if (dto.getLocalCurrencyQueries() != null && !dto.getLocalCurrencyQueries().isEmpty()) {
            McQueryTemplate localTemplate = buildAndSaveTemplate(dto.getLocalCurrencyQueries(), cfg.getLineCode(), "LOCAL");
            if (localTemplate != null) {
                cfg.setLocalQueryTemplate(localTemplate);
                cfg.setLocalAmountSql(localTemplate.getGeneratedSql());
            }
        }

        // Fallback: if calculateRate true and local template missing, reuse international
        if (cfg.getCalculateRate() && cfg.getLocalQueryTemplate() == null && cfg.getQueryTemplate() != null) {
            cfg.setLocalQueryTemplate(cfg.getQueryTemplate());
            cfg.setLocalAmountSql(cfg.getSqlQuery());
        }

        return cfg;
    }

    private void applyDtoToEntity(ReportLineConfig cfg, GlConfigDto dto) {
        if (dto.getLineCode() != null) cfg.setLineCode(dto.getLineCode());
        if (dto.getDisplayName() != null) cfg.setDisplayName(dto.getDisplayName());
        if (dto.getGlNumber() != null) cfg.setGlNumber(dto.getGlNumber());
        if (dto.getCountryCode() != null) cfg.setCountryCode(dto.getCountryCode());
        if (dto.getPostingGl() != null) cfg.setPostingGl(dto.getPostingGl());
        if (dto.getGroupName() != null) cfg.setGroupName(dto.getGroupName());
        if (dto.getDisplayOrder() != null) cfg.setDisplayOrder(dto.getDisplayOrder());
        if (dto.getShowInReport() != null) cfg.setShowInReport(dto.getShowInReport());
        if (dto.getActive() != null) cfg.setActive(dto.getActive());

        // Update currency flags and codes for dual currency support
        if (dto.getHasLocalCurrency() != null) cfg.setHasLocalCurrency(dto.getHasLocalCurrency());
        if (dto.getHasInternationalCurrency() != null) cfg.setHasInternationalCurrency(dto.getHasInternationalCurrency());
        if (dto.getLocalCurrencyCode() != null) cfg.setLocalCurrencyCode(dto.getLocalCurrencyCode());
        if (dto.getInternationalCurrencyCode() != null) cfg.setInternationalCurrencyCode(dto.getInternationalCurrencyCode());

        // Update main currency code
        if (Boolean.TRUE.equals(dto.getHasInternationalCurrency()) && dto.getInternationalCurrencyCode() != null) {
            cfg.setCurrencyCode(dto.getInternationalCurrencyCode());
        } else if (Boolean.TRUE.equals(dto.getHasLocalCurrency()) && dto.getLocalCurrencyCode() != null) {
            cfg.setCurrencyCode(dto.getLocalCurrencyCode());
        }

        if (dto.getPostingNarrationPrefix() != null) {
            cfg.setPostingNarrationPattern(dto.getPostingNarrationPrefix() + " {DATE}");
        }

        if (dto.getEntryType() != null) {
            try { cfg.setEntryType(ReportLineConfig.EntryType.valueOf(dto.getEntryType())); } catch (Exception ignored) {}
        }
        if (dto.getLineType() != null) {
            try { cfg.setLineType(ReportLineConfig.ReportLineType.valueOf(dto.getLineType())); } catch (Exception ignored) {}
        }

        if (dto.getCalculateRate() != null) cfg.setCalculateRate(dto.getCalculateRate());

        // Rebuild templates if new components provided
        if (dto.getInternationalCurrencyQueries() != null && !dto.getInternationalCurrencyQueries().isEmpty()) {
            McQueryTemplate intlTemplate = buildAndSaveTemplate(dto.getInternationalCurrencyQueries(), cfg.getLineCode(), "INT");
            if (intlTemplate != null) {
                cfg.setQueryTemplate(intlTemplate);
                cfg.setSqlQuery(intlTemplate.getGeneratedSql());
            }
        }

        if (dto.getLocalCurrencyQueries() != null && !dto.getLocalCurrencyQueries().isEmpty()) {
            McQueryTemplate localTemplate = buildAndSaveTemplate(dto.getLocalCurrencyQueries(), cfg.getLineCode(), "LOCAL");
            if (localTemplate != null) {
                cfg.setLocalQueryTemplate(localTemplate);
                cfg.setLocalAmountSql(localTemplate.getGeneratedSql());
            }
        }
    }

    private McQueryTemplate buildAndSaveTemplate(List<QueryComponentDto> components, String lineCode, String suffix) {
        if (components == null || components.isEmpty()) return null;

        try {
            List<String> componentCodes = new ArrayList<>();
            List<McQueryComponent> savedComponents = new ArrayList<>();

            // Create and save each component
            for (QueryComponentDto comp : components) {
                String code = (lineCode != null ? lineCode : "COMP") + "_" + suffix + "_" +
                        (comp.getComponentOrder() != null ? comp.getComponentOrder() : componentCodes.size() + 1);

                // Ensure unique code
                String baseCode = code;
                int attempt = 1;
                while (componentRepo.existsByComponentCode(code)) {
                    code = baseCode + "_" + (attempt++);
                }

                McQueryComponent entity = new McQueryComponent();
                entity.setComponentCode(code);
                entity.setDescription(comp.getComponentName());
                entity.setTableName(comp.getSourceTable());
                entity.setSourceTable(comp.getSourceTable()); // Also set source_table for DB compatibility
                entity.setAggregationColumn(comp.getAggregationField());

                // Aggregation type
                try {
                    entity.setAggregationType(McQueryComponent.AggregationType.valueOf(
                            comp.getAggregationType() != null ? comp.getAggregationType() : "SUM"));
                } catch (Exception e) {
                    entity.setAggregationType(McQueryComponent.AggregationType.SUM);
                }

                // Column transform based on flags
                if (Boolean.TRUE.equals(comp.getUseCastReplace())) {
                    entity.setColumnTransform(McQueryComponent.ColumnTransform.CAST_REPLACE_COMMA);
                } else if (Boolean.TRUE.equals(comp.getUseAbsoluteValue())) {
                    entity.setColumnTransform(McQueryComponent.ColumnTransform.ABS);
                } else if (Boolean.TRUE.equals(comp.getUseCoalesce())) {
                    entity.setColumnTransform(McQueryComponent.ColumnTransform.COALESCE_ZERO);
                } else {
                    entity.setColumnTransform(McQueryComponent.ColumnTransform.NONE);
                }

                // Build WHERE conditions JSON
                if (comp.getConditions() != null && !comp.getConditions().isEmpty()) {
                    List<Map<String, Object>> condList = new ArrayList<>();
                    for (ConditionDto cond : comp.getConditions()) {
                        Map<String, Object> m = new HashMap<>();
                        m.put("column", cond.getFieldName());
                        m.put("operator", mapOperator(cond.getOperator()));

                        // Handle parameter placeholders
                        if (Boolean.TRUE.equals(cond.getIsParameter()) &&
                                "recon_date".equalsIgnoreCase(cond.getFieldValue())) {
                            m.put("value", ":recon_date");
                        } else {
                            m.put("value", cond.getFieldValue());
                        }
                        condList.add(m);
                    }
                    entity.setWhereConditionsJson(objectMapper.writeValueAsString(condList));
                }

                entity = componentRepo.save(entity);
                componentCodes.add(entity.getComponentCode());
                savedComponents.add(entity);
            }

            // Build formula from components with combine operators
            StringBuilder formula = new StringBuilder();
            for (int i = 0; i < components.size(); i++) {
                String code = componentCodes.get(i);
                String op = components.get(i).getCombineOperator();

                if (i == 0 || op == null || "NONE".equalsIgnoreCase(op)) {
                    if (i > 0) formula.append(" + "); // Default to ADD if NONE specified after first
                    formula.append(code);
                } else {
                    formula.append(" ").append(mapCombineOperator(op)).append(" ").append(code);
                }
            }

            // Create and save template
            McQueryTemplate template = new McQueryTemplate();
            String templateCode = (lineCode != null ? lineCode : "TPL") + "_" + suffix + "_TPL";
            String baseTemplateCode = templateCode;
            int attempt = 1;
            while (templateRepo.existsByTemplateCode(templateCode)) {
                templateCode = baseTemplateCode + "_" + (attempt++);
            }

            template.setTemplateCode(templateCode);
            template.setDescription(lineCode + " " + suffix + " template");
            template.setFormula(formula.toString());
            template.setApplyAbs(true);
            template.setApplyCoalesce(true);
            template.setOutputAlias("amount");

            // Generate SQL directly from saved components (don't rely on repository lookup)
            String sql = buildSqlFromSavedComponents(savedComponents, components, template);
            template.setGeneratedSql(sql);
            template.setSqlGeneratedAt(java.time.LocalDateTime.now());

            log.info("Generated SQL for {}: {}", templateCode, sql);

            return templateRepo.save(template);

        } catch (Exception e) {
            log.error("Failed to build template for {}: {}", suffix, e.getMessage(), e);
            return null;
        }
    }

    /**
     * Build SQL directly from saved components without repository lookup.
     * This ensures the SQL is generated correctly even before transaction commits.
     */
    private String buildSqlFromSavedComponents(List<McQueryComponent> savedComponents,
                                                List<QueryComponentDto> dtos,
                                                McQueryTemplate template) {
        if (savedComponents == null || savedComponents.isEmpty()) return null;

        List<String> subqueries = new ArrayList<>();

        for (McQueryComponent comp : savedComponents) {
            StringBuilder sql = new StringBuilder("SELECT ");

            // Build column expression with transform
            String column = comp.getAggregationColumn();
            if (column == null || column.isBlank()) column = "*";

            McQueryComponent.ColumnTransform transform = comp.getColumnTransform();
            if (transform != null) {
                column = switch (transform) {
                    case CAST_REPLACE_COMMA -> "CAST(REPLACE(" + column + ", ',', '') AS DOUBLE)";
                    case ABS -> "ABS(" + column + ")";
                    case CAST_DOUBLE -> "CAST(" + column + " AS DOUBLE)";
                    case COALESCE_ZERO -> "COALESCE(" + column + ", 0)";
                    case NONE -> column;
                };
            }

            // Add aggregation
            McQueryComponent.AggregationType aggType = comp.getAggregationType();
            if (aggType != null && aggType != McQueryComponent.AggregationType.NONE) {
                sql.append(aggType.name()).append("(").append(column).append(")");
            } else {
                sql.append(column);
            }

            sql.append(" FROM ").append(comp.getTableName());

            // Build WHERE clause from JSON
            String whereJson = comp.getWhereConditionsJson();
            if (whereJson != null && !whereJson.isBlank()) {
                try {
                    List<Map<String, Object>> conditions = objectMapper.readValue(
                            whereJson, new com.fasterxml.jackson.core.type.TypeReference<>() {});
                    if (!conditions.isEmpty()) {
                        sql.append(" WHERE ");
                        List<String> whereParts = new ArrayList<>();
                        for (Map<String, Object> cond : conditions) {
                            String col = (String) cond.get("column");
                            String op = (String) cond.get("operator");
                            Object val = cond.get("value");

                            if (col == null || op == null) continue;

                            String part;
                            if (val instanceof String strVal && strVal.startsWith(":")) {
                                // Parameter placeholder
                                part = col + " " + op + " " + strVal;
                            } else {
                                part = col + " " + op + " '" + String.valueOf(val).replace("'", "''") + "'";
                            }
                            whereParts.add(part);
                        }
                        sql.append(String.join(" AND ", whereParts));
                    }
                } catch (Exception e) {
                    log.warn("Failed to parse WHERE JSON for component {}: {}", comp.getComponentCode(), e.getMessage());
                }
            }

            subqueries.add("COALESCE((" + sql + "), 0)");
        }

        // Combine subqueries with operators
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < subqueries.size(); i++) {
            if (i > 0) {
                String op = (dtos != null && i < dtos.size() && dtos.get(i).getCombineOperator() != null)
                        ? mapCombineOperator(dtos.get(i).getCombineOperator())
                        : "+";
                result.append(" ").append(op).append(" ");
            }
            result.append(subqueries.get(i));
        }

        // Apply outer wrappers
        String expr = result.toString();
        if (Boolean.TRUE.equals(template.getApplyAbs())) {
            expr = "ABS(" + expr + ")";
        }
        if (Boolean.TRUE.equals(template.getApplyCoalesce())) {
            expr = "COALESCE(" + expr + ", 0)";
        }

        return "SELECT " + expr + " AS " + (template.getOutputAlias() != null ? template.getOutputAlias() : "amount");
    }

    private String buildSqlFromComponents(List<QueryComponentDto> components) {
        if (components == null || components.isEmpty()) return null;

        try {
            List<String> subqueries = new ArrayList<>();

            for (QueryComponentDto comp : components) {
                StringBuilder sql = new StringBuilder("SELECT ");

                // Build aggregation expression
                String column = comp.getAggregationField();
                if (Boolean.TRUE.equals(comp.getUseCastReplace())) {
                    column = "CAST(REPLACE(" + column + ", ',', '') AS DOUBLE)";
                }

                String aggType = comp.getAggregationType() != null ? comp.getAggregationType() : "SUM";
                sql.append(aggType).append("(").append(column).append(")");

                sql.append(" FROM ").append(comp.getSourceTable());

                // Build WHERE clause
                if (comp.getConditions() != null && !comp.getConditions().isEmpty()) {
                    sql.append(" WHERE ");
                    List<String> whereParts = new ArrayList<>();
                    for (ConditionDto cond : comp.getConditions()) {
                        String part = cond.getFieldName() + " " + mapOperator(cond.getOperator()) + " ";
                        if (Boolean.TRUE.equals(cond.getIsParameter())) {
                            part += ":" + cond.getFieldValue();
                        } else {
                            part += "'" + cond.getFieldValue() + "'";
                        }
                        whereParts.add(part);
                    }
                    sql.append(String.join(" AND ", whereParts));
                }

                subqueries.add("COALESCE((" + sql + "), 0)");
            }

            // Combine with operators
            StringBuilder result = new StringBuilder("SELECT ABS(");
            for (int i = 0; i < subqueries.size(); i++) {
                if (i > 0) {
                    String op = components.get(i).getCombineOperator();
                    result.append(" ").append(mapCombineOperator(op != null ? op : "ADD")).append(" ");
                }
                result.append(subqueries.get(i));
            }
            result.append(") AS amount");

            return result.toString();

        } catch (Exception e) {
            log.error("Error building SQL from components: {}", e.getMessage(), e);
            return null;
        }
    }

    private String mapOperator(String op) {
        if (op == null) return "=";
        return switch (op.toUpperCase()) {
            case "EQUALS" -> "=";
            case "NOT_EQUALS" -> "!=";
            case "GREATER_THAN" -> ">";
            case "LESS_THAN" -> "<";
            case "GREATER_THAN_OR_EQUALS" -> ">=";
            case "LESS_THAN_OR_EQUALS" -> "<=";
            case "LIKE" -> "LIKE";
            case "IN" -> "IN";
            case "NOT_IN" -> "NOT IN";
            case "IS_NULL" -> "IS NULL";
            case "IS_NOT_NULL" -> "IS NOT NULL";
            case "BETWEEN" -> "BETWEEN";
            default -> "=";
        };
    }

    private String mapCombineOperator(String op) {
        if (op == null) return "+";
        return switch (op.toUpperCase()) {
            case "ADD" -> "+";
            case "SUBTRACT" -> "-";
            case "MULTIPLY" -> "*";
            case "DIVIDE" -> "/";
            case "NONE" -> "+";
            default -> "+";
        };
    }

    private String generateLineCode() {
        return "GL_" + System.currentTimeMillis();
    }
}
