package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.Set;
import java.util.TreeSet;


@Slf4j
@Component
@Profile("dev-utils")
@RequiredArgsConstructor
public class DynamicColumnMappingDevUtils implements CommandLineRunner {

    private final DynamicColumnMapper columnMapper;

    @Override
    public void run(String... args) {
        log.info("=================================================================");
        log.info("Dynamic Column Mapping - Development Utilities");
        log.info("=================================================================\n");

        printAllAvailableColumns();
        printColumnsByType();
        printSampleConfiguration();
        printUsageExamples();
    }

    /**
     * Print all available columns in TransactionRecord
     */
    private void printAllAvailableColumns() {
        log.info("Available TransactionRecord Columns:");
        log.info("-------------------------------------");

        Set<String> columns = new TreeSet<>(columnMapper.getAllAvailableColumns());
        int count = 1;
        for (String column : columns) {
            Class<?> type = columnMapper.getColumnType(column);
            String typeStr = type != null ? type.getSimpleName() : "Unknown";
            log.info("  {}. {} ({})", String.format("%2d", count++), column, typeStr);
        }

        log.info("\nTotal: {} columns\n", columns.size());
    }

    /**
     * Print columns grouped by type
     */
    private void printColumnsByType() {
        log.info("Columns by Type:");
        log.info("----------------");

        log.info("\nString Columns:");
        columnMapper.getStringColumns().stream()
                .sorted()
                .forEach(col -> log.info("  - {}", col));

        log.info("\nNumeric Columns:");
        columnMapper.getNumericColumns().stream()
                .sorted()
                .forEach(col -> log.info("  - {}", col));

        log.info("\nDate Columns:");
        columnMapper.getDateColumns().stream()
                .sorted()
                .forEach(col -> log.info("  - {}", col));

        log.info("");
    }

    /**
     * Print sample JSON configuration
     */
    private void printSampleConfiguration() {
        log.info("Sample JSON Configuration:");
        log.info("--------------------------");

        StringBuilder json = new StringBuilder();
        json.append("{\n");
        json.append("  \"columns\": {\n");

        // Show a few example columns
        String[] exampleColumns = {"customerAccount", "tranDate", "tranAmount", "tranType", "debitAmount", "creditAmount"};
        for (int i = 0; i < exampleColumns.length; i++) {
            String col = exampleColumns[i];
            Class<?> type = columnMapper.getColumnType(col);
            String typeStr = getJsonType(type);
            boolean isDate = columnMapper.isDateColumn(col);

            json.append("    \"").append(col).append("\": {\n");
            json.append("      \"index\": ").append(i).append(",\n");
            json.append("      \"mandatory\": true,\n");
            json.append("      \"type\": \"").append(typeStr).append("\"");

            if (isDate) {
                json.append(",\n");
                json.append("      \"format\": \"yyyy-MM-dd HH:mm:ss\"\n");
            } else {
                json.append("\n");
            }

            json.append("    }");
            if (i < exampleColumns.length - 1) {
                json.append(",");
            }
            json.append("\n");
        }

        json.append("  }\n");
        json.append("}\n");

        log.info("{}\n", json);
    }

    /**
     * Print usage examples
     */
    private void printUsageExamples() {
        log.info("Usage Examples:");
        log.info("---------------");

        log.info("\n1. Check if column is valid:");
        log.info("   boolean valid = columnMapper.isValidColumn(\"customerAccount\");");
        log.info("   Result: {}", columnMapper.isValidColumn("customerAccount"));

        log.info("\n2. Resolve column alias:");
        log.info("   String resolved = columnMapper.resolveColumnName(\"account\");");
        log.info("   Result: {}", columnMapper.resolveColumnName("account"));

        log.info("\n3. Get column type:");
        log.info("   Class<?> type = columnMapper.getColumnType(\"tranAmount\");");
        log.info("   Result: {}", columnMapper.getColumnType("tranAmount"));

        log.info("\n4. Check if date column:");
        log.info("   boolean isDate = columnMapper.isDateColumn(\"tranDate\");");
        log.info("   Result: {}", columnMapper.isDateColumn("tranDate"));

        log.info("\n5. Check if numeric column:");
        log.info("   boolean isNumeric = columnMapper.isNumericColumn(\"tranAmount\");");
        log.info("   Result: {}", columnMapper.isNumericColumn("tranAmount"));

        log.info("");
    }

    /**
     * Get JSON type string from Java type
     */
    private String getJsonType(Class<?> type) {
        if (type == null) return "unknown";

        if (type.equals(String.class)) return "string";
        if (type.equals(java.math.BigDecimal.class)) return "decimal";
        if (type.equals(Long.class) || type.equals(Integer.class)) return "integer";
        if (type.equals(Boolean.class)) return "boolean";
        if (type.equals(java.time.LocalDateTime.class) || type.equals(java.util.Date.class)) return "datetime";

        return "unknown";
    }

    /**
     * Generate full documentation string
     */
    public String generateFullDocumentation() {
        return columnMapper.generateColumnDocumentation();
    }

    /**
     * Validate a test configuration
     */
    public void validateTestConfig(java.util.Map<String, ?> columns) {
        log.info("Validating test configuration...");

        java.util.List<String> invalidColumns = columnMapper.validateColumns(columns);

        if (invalidColumns.isEmpty()) {
            log.info("✓ All columns are valid!");
        } else {
            log.warn("✗ Invalid columns found: {}", invalidColumns);
            log.warn("Available columns: {}", columnMapper.getAllAvailableColumns());
        }
    }
}
