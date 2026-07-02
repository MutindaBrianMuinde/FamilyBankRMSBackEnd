package co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.ATM.Utils.config;

import co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.ATM.Utils.config.dto.ConditionDto;
import co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.ATM.Utils.config.dto.QueryComponentDto;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Service to build SQL queries dynamically from McQueryComponent and McQueryTemplate configurations.
 * Supports:
 *   - Single component queries
 *   - Combined queries with +, -, *, / operators
 *   - Special column transformations (CAST/REPLACE for comma-formatted numbers)
 *   - Multipliers
 *   - ABS and COALESCE wrappers
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class QueryBuilderService {

    private final McQueryComponentRepository componentRepository;
    private final McQueryTemplateRepository templateRepository;
    private final ObjectMapper objectMapper;

    /**
     * Build SQL for a single component.
     */
    public String buildComponentSql(McQueryComponent component) {
        StringBuilder sql = new StringBuilder();
        sql.append("SELECT ");

        // Build the aggregation expression
        String columnExpr = buildColumnExpression(component);
        String aggExpr = buildAggregationExpression(component.getAggregationType(), columnExpr);

        // Apply multiplier if present
        if (component.getMultiplier() != null && component.getMultiplier() != 1.0) {
            aggExpr = "(" + aggExpr + ") * " + component.getMultiplier();
        }

        sql.append(aggExpr);
        sql.append(" FROM ").append(component.getTableName());

        // Build WHERE clause
        String whereClause = buildWhereClause(component.getWhereConditionsJson());
        if (!whereClause.isEmpty()) {
            sql.append(" WHERE ").append(whereClause);
        }

        return sql.toString();
    }

    /**
     * Build the column expression with optional transformations.
     */
    private String buildColumnExpression(McQueryComponent component) {
        String column = component.getAggregationColumn();
        if (column == null || column.isBlank()) {
            return "*";
        }

        McQueryComponent.ColumnTransform transform = component.getColumnTransform();
        if (transform == null) {
            transform = McQueryComponent.ColumnTransform.NONE;
        }

        return switch (transform) {
            case CAST_REPLACE_COMMA -> "CAST(REPLACE(" + column + ", ',', '') AS DOUBLE)";
            case ABS -> "ABS(" + column + ")";
            case CAST_DOUBLE -> "CAST(" + column + " AS DOUBLE)";
            case COALESCE_ZERO -> "COALESCE(" + column + ", 0)";
            case NONE -> column;
        };
    }

    /**
     * Build aggregation expression.
     */
    private String buildAggregationExpression(McQueryComponent.AggregationType aggType, String columnExpr) {
        if (aggType == null || aggType == McQueryComponent.AggregationType.NONE) {
            return columnExpr;
        }
        return aggType.name() + "(" + columnExpr + ")";
    }

    /**
     * Build WHERE clause from JSON conditions.
     * Expected JSON format:
     * [
     *   {"column": "telcom", "operator": "=", "value": "POS"},
     *   {"column": "country", "operator": "IN", "value": ["KENYA", "KENYA ECOM"]},
     *   {"column": "recon_date", "operator": "=", "value": ":recon_date"}
     * ]
     */
    private String buildWhereClause(String conditionsJson) {
        if (conditionsJson == null || conditionsJson.isBlank()) {
            return "";
        }

        try {
            List<Map<String, Object>> conditions = objectMapper.readValue(
                conditionsJson, new TypeReference<List<Map<String, Object>>>() {}
            );

            List<String> clauses = new ArrayList<>();
            for (Map<String, Object> cond : conditions) {
                String column = (String) cond.get("column");
                String operator = (String) cond.get("operator");
                Object value = cond.get("value");

                if (column == null || operator == null) continue;

                String clause = buildConditionClause(column, operator, value);
                if (!clause.isEmpty()) {
                    clauses.add(clause);
                }
            }

            return String.join(" AND ", clauses);
        } catch (Exception e) {
            log.error("Failed to parse WHERE conditions JSON: {}", conditionsJson, e);
            return "";
        }
    }

    /**
     * Build a single condition clause.
     */
    private String buildConditionClause(String column, String operator, Object value) {
        String op = operator.toUpperCase().trim();

        if (value == null) {
            if ("IS NULL".equals(op)) return column + " IS NULL";
            if ("IS NOT NULL".equals(op)) return column + " IS NOT NULL";
            return "";
        }

        // Handle parameter placeholders (e.g., :recon_date)
        if (value instanceof String strVal && strVal.startsWith(":")) {
            return column + " " + op + " " + strVal;
        }

        // Handle IN operator with list values
        if ("IN".equals(op) && value instanceof List<?> listVal) {
            List<String> quotedValues = new ArrayList<>();
            for (Object v : listVal) {
                quotedValues.add("'" + escapeValue(String.valueOf(v)) + "'");
            }
            return column + " IN (" + String.join(", ", quotedValues) + ")";
        }

        // Handle OR conditions within a single value (e.g., mystatus = 'REVERSAL' OR mystatus = 'ATM REVERSAL')
        if ("OR".equals(op) && value instanceof List<?> orValues) {
            List<String> orClauses = new ArrayList<>();
            for (Object v : orValues) {
                orClauses.add(column + " = '" + escapeValue(String.valueOf(v)) + "'");
            }
            return "(" + String.join(" OR ", orClauses) + ")";
        }

        // Standard comparison
        String quotedValue = "'" + escapeValue(String.valueOf(value)) + "'";
        return column + " " + op + " " + quotedValue;
    }

    private String escapeValue(String value) {
        return value.replace("'", "''");
    }

    /**
     * Build complete SQL from a template that combines multiple components.
     */
    public String buildTemplateSql(McQueryTemplate template) {
        String formula = template.getFormula();
        if (formula == null || formula.isBlank()) {
            return null;
        }

        // Extract all component codes from formula
        Set<String> componentCodes = extractComponentCodes(formula);

        // Build subquery for each component
        Map<String, String> componentSubqueries = new HashMap<>();
        for (String code : componentCodes) {
            Optional<McQueryComponent> compOpt = componentRepository.findByComponentCode(code);
            if (compOpt.isEmpty()) {
                log.warn("Component not found: {}", code);
                continue;
            }
            String subquery = buildComponentSql(compOpt.get());
            // Wrap in COALESCE to handle NULL results
            componentSubqueries.put(code, "COALESCE((" + subquery + "), 0)");
        }

        // Replace component codes in formula with their subqueries
        String sqlExpression = formula;
        for (Map.Entry<String, String> entry : componentSubqueries.entrySet()) {
            // Use word boundary to avoid partial replacements
            sqlExpression = sqlExpression.replaceAll("\\b" + Pattern.quote(entry.getKey()) + "\\b",
                Matcher.quoteReplacement(entry.getValue()));
        }

        // Build final SELECT
        StringBuilder sql = new StringBuilder("SELECT ");

        // Apply ABS if configured
        if (Boolean.TRUE.equals(template.getApplyAbs())) {
            sqlExpression = "ABS(" + sqlExpression + ")";
        }

        // Apply COALESCE if configured (outer wrap)
        if (Boolean.TRUE.equals(template.getApplyCoalesce())) {
            sqlExpression = "COALESCE(" + sqlExpression + ", 0)";
        }

        sql.append(sqlExpression);
        sql.append(" AS ").append(template.getOutputAlias() != null ? template.getOutputAlias() : "amount");

        return sql.toString();
    }

    /**
     * Extract component codes from a formula string.
     * Matches uppercase identifiers with underscores (e.g., COMP_A, MASTERSETREPORT_POS_PURCHASE)
     */
    private Set<String> extractComponentCodes(String formula) {
        Set<String> codes = new HashSet<>();
        // Match alphanumeric + underscore sequences that look like component codes
        Pattern pattern = Pattern.compile("\\b([A-Z][A-Z0-9_]+)\\b");
        Matcher matcher = pattern.matcher(formula);
        while (matcher.find()) {
            String match = matcher.group(1);
            // Exclude SQL keywords
            if (!isSqlKeyword(match)) {
                codes.add(match);
            }
        }
        return codes;
    }

    private boolean isSqlKeyword(String word) {
        Set<String> keywords = Set.of("SELECT", "FROM", "WHERE", "AND", "OR", "IN", "AS",
            "SUM", "COUNT", "AVG", "MAX", "MIN", "ABS", "COALESCE", "CAST", "REPLACE", "DOUBLE",
            "NULL", "TRUE", "FALSE", "LIKE", "BETWEEN", "NOT", "IS");
        return keywords.contains(word.toUpperCase());
    }

    /**
     * Generate and cache SQL for a template.
     */
    public McQueryTemplate generateAndSaveTemplateSql(Long templateId) {
        McQueryTemplate template = templateRepository.findById(templateId)
            .orElseThrow(() -> new RuntimeException("Template not found: " + templateId));

        String sql = buildTemplateSql(template);
        template.setGeneratedSql(sql);
        template.setSqlGeneratedAt(LocalDateTime.now());

        return templateRepository.save(template);
    }

    /**
     * Get available tables for the query builder UI.
     * Returns a list of known table names used in existing configurations.
     */
    public List<String> getAvailableTables() {
        return List.of(
            "mastersetreport",
            "mastersetpos",
            "masterset_atm_transactions",
            "masterset_atm_posting",
            "mastersetinvoice",
            "masterset_issuing"
        );
    }

    /**
     * Get column suggestions for a given table.
     * This could be enhanced to read from information_schema in the future.
     */
    public Map<String, List<String>> getTableColumns() {
        Map<String, List<String>> tableColumns = new HashMap<>();

        tableColumns.put("mastersetreport", List.of(
            "amount", "trans_fee", "recon_currency_code", "telcom", "mystatus",
            "country", "recon_date"
        ));

        tableColumns.put("mastersetpos", List.of(
            "settl_amount", "settl_curr", "trans_curr", "type", "explanation",
            "trans_type", "recon_date"
        ));

        tableColumns.put("masterset_atm_transactions", List.of(
            "ab", "ad", "r", "z", "type", "recon_date"
        ));

        tableColumns.put("masterset_atm_posting", List.of(
            "amount", "interchange_amount", "description", "currency", "recon_date"
        ));

        tableColumns.put("mastersetinvoice", List.of(
            "net_amount", "type", "net_amount_details", "recon_date"
        ));

        tableColumns.put("masterset_issuing", List.of(
            "amount1", "type", "explanation", "recon_date"
        ));

        return tableColumns;
    }

    /**
     * Build and save McQueryTemplate from DTO components (used by controllers).
     * This method creates McQueryComponent entities and combines them into a template.
     */
    public McQueryTemplate buildAndSaveTemplateFromComponents(
            List<QueryComponentDto> components,
            String lineCode,
            String suffix,
            McQueryComponentRepository compRepo,
            McQueryTemplateRepository tplRepo,
            ObjectMapper mapper) {

        log.info("=== buildAndSaveTemplateFromComponents called for {} {} with {} components ===",
                 lineCode, suffix, components != null ? components.size() : 0);

        if (components == null || components.isEmpty()) {
            log.warn("No components provided for {} {}", lineCode, suffix);
            return null;
        }

        try {
            List<String> componentCodes = new ArrayList<>();
            List<McQueryComponent> savedComponents = new ArrayList<>();

            // Create and save each component
            for (QueryComponentDto comp : components) {
                log.info("Processing component: sourceTable={}, aggregationField={}, aggregationType={}",
                         comp.getSourceTable(), comp.getAggregationField(), comp.getAggregationType());

                String code = (lineCode != null ? lineCode : "COMP") + "_" + suffix + "_" +
                        (comp.getComponentOrder() != null ? comp.getComponentOrder() : componentCodes.size() + 1);

                // Ensure unique code
                String baseCode = code;
                int attempt = 1;
                while (compRepo.existsByComponentCode(code)) {
                    code = baseCode + "_" + (attempt++);
                }

                McQueryComponent entity = new McQueryComponent();
                entity.setComponentCode(code);
                entity.setDescription(comp.getComponentName());
                entity.setTableName(comp.getSourceTable());
                entity.setSourceTable(comp.getSourceTable()); // Also set source_table for DB compatibility
                // use aggregationField from DTO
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
                        m.put("logicalOperator", cond.getLogicalOperator() != null ? cond.getLogicalOperator() : "AND");

                        if (Boolean.TRUE.equals(cond.getIsParameter()) &&
                                "recon_date".equalsIgnoreCase(cond.getFieldValue())) {
                            m.put("value", ":recon_date");
                        } else {
                            m.put("value", cond.getFieldValue());
                        }
                        condList.add(m);
                    }
                    entity.setWhereConditionsJson(mapper.writeValueAsString(condList));
                }

                entity = compRepo.save(entity);
                componentCodes.add(entity.getComponentCode());
                savedComponents.add(entity);
            }

            // Build formula from components with combine operators
            StringBuilder formula = new StringBuilder();
            for (int i = 0; i < components.size(); i++) {
                String code = componentCodes.get(i);
                String op = components.get(i).getCombineOperator();

                if (i == 0 || op == null || "NONE".equalsIgnoreCase(op)) {
                    if (i > 0) formula.append(" + ");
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
            while (tplRepo.existsByTemplateCode(templateCode)) {
                templateCode = baseTemplateCode + "_" + (attempt++);
            }

            template.setTemplateCode(templateCode);
            template.setDescription(lineCode + " " + suffix + " template");
            template.setFormula(formula.toString());
            template.setApplyAbs(true);
            template.setApplyCoalesce(true);
            template.setOutputAlias("amount");

            // Generate SQL directly from saved components (don't rely on repository lookup)
            String sql = buildSqlFromComponents(savedComponents, components, template);
            template.setGeneratedSql(sql);
            template.setSqlGeneratedAt(LocalDateTime.now());

            log.info("Generated SQL for {}: {}", templateCode, sql);

            return tplRepo.save(template);

        } catch (Exception e) {
            log.error("Failed to build template for {}: {}", suffix, e.getMessage(), e);
            return null;
        }
    }

    /**
     * Build SQL directly from saved components without repository lookup.
     * This ensures the SQL is generated correctly even before transaction commits.
     */
    private String buildSqlFromComponents(List<McQueryComponent> savedComponents,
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

            // Build WHERE clause from JSON with proper OR/AND grouping
            String whereJson = comp.getWhereConditionsJson();
            if (whereJson != null && !whereJson.isBlank()) {
                try {
                    List<Map<String, Object>> conditions = objectMapper.readValue(
                            whereJson, new com.fasterxml.jackson.core.type.TypeReference<>() {});
                    if (!conditions.isEmpty()) {
                        sql.append(" WHERE ");
                        String whereClause = buildWhereClauseWithGrouping(conditions);
                        sql.append(whereClause);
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

    /**
     * Build WHERE clause with proper AND/OR grouping.
     * Groups consecutive OR conditions together with parentheses.
     *
     * Example input conditions:
     *   [recon_currency_code = '840-USD' (AND), telcom = 'ISUING' (AND),
     *    country = 'KENYA' (AND), mystatus = 'ATM' (AND), mystatus = 'PURCHASE' (OR)]
     *
     * Expected output:
     *   recon_currency_code = '840-USD' AND telcom = 'ISUING' AND country = 'KENYA' AND (mystatus = 'ATM' OR mystatus = 'PURCHASE')
     */
    private String buildWhereClauseWithGrouping(List<Map<String, Object>> conditions) {
        if (conditions == null || conditions.isEmpty()) return "";

        // Build individual condition expressions
        List<ConditionPart> parts = new ArrayList<>();
        for (Map<String, Object> cond : conditions) {
            String col = (String) cond.get("column");
            String op = (String) cond.get("operator");
            Object val = cond.get("value");
            String logicalOp = (String) cond.get("logicalOperator");

            if (col == null || op == null) continue;

            String expr;
            if (val instanceof String strVal && strVal.startsWith(":")) {
                // Parameter placeholder
                expr = col + " " + op + " " + strVal;
            } else {
                expr = col + " " + op + " '" + String.valueOf(val).replace("'", "''") + "'";
            }

            parts.add(new ConditionPart(expr, logicalOp != null ? logicalOp.toUpperCase() : "AND"));
        }

        if (parts.isEmpty()) return "";

        // Now build the WHERE clause with proper grouping
        // Strategy: Find sequences where OR follows AND and group them
        StringBuilder result = new StringBuilder();

        int i = 0;
        while (i < parts.size()) {
            ConditionPart current = parts.get(i);

            // Check if this starts an OR group (next condition has OR)
            if (i + 1 < parts.size() && "OR".equals(parts.get(i + 1).logicalOp)) {
                // Start OR group
                StringBuilder orGroup = new StringBuilder("(");
                orGroup.append(current.expression);

                // Add all consecutive OR conditions
                int j = i + 1;
                while (j < parts.size() && "OR".equals(parts.get(j).logicalOp)) {
                    orGroup.append(" OR ").append(parts.get(j).expression);
                    j++;
                }
                orGroup.append(")");

                if (result.length() > 0) {
                    result.append(" AND ");
                }
                result.append(orGroup);

                i = j; // Skip past all OR conditions we processed
            } else {
                // Regular AND condition
                if (result.length() > 0) {
                    result.append(" AND ");
                }
                result.append(current.expression);
                i++;
            }
        }

        return result.toString();
    }

    /**
     * Helper class for WHERE clause building
     */
    private static class ConditionPart {
        String expression;
        String logicalOp; // AND or OR - this is the operator BEFORE this condition

        ConditionPart(String expression, String logicalOp) {
            this.expression = expression;
            this.logicalOp = logicalOp;
        }
    }
}
