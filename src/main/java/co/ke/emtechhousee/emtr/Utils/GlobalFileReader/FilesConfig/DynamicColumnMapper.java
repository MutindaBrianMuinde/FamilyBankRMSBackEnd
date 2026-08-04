package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.TransactionRecord;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Dynamic Column Mapper - Uses TransactionRecord as Single Source of Truth
 * 
 * This class uses reflection to dynamically discover all fields in TransactionRecord
 * and provides utilities to map configuration columns to TransactionRecord fields.
 * 
 * Benefits:
 * - Add a field to TransactionRecord, and it's automatically available for mapping
 * - No need to manually update validators, processors, or readers
 * - Centralized control through TransactionRecord DTO
 * - Type-safe field discovery and validation
 * 
 * @author jmngige
 * @since 2026-01-27
 */
@Slf4j
@Component
public class DynamicColumnMapper {

    /**
     * Cache of all available TransactionRecord fields for performance
     */
    private static final Map<String, Field> TRANSACTION_RECORD_FIELDS = discoverTransactionRecordFields();

    /**
     * Mapping of common column name aliases to canonical TransactionRecord field names
     * This handles variations in naming conventions (e.g., "account" -> "customerAccount")
     */
    private static final Map<String, String> COLUMN_ALIASES = initializeColumnAliases();

    /**
     * Discover all fields in TransactionRecord using reflection
     * This is the single source of truth for all available columns
     */
    private static Map<String, Field> discoverTransactionRecordFields() {
        Map<String, Field> fields = new HashMap<>();
        
        for (Field field : TransactionRecord.class.getDeclaredFields()) {
            field.setAccessible(true);
            // Store field by its exact name (case-sensitive)
            fields.put(field.getName(), field);
            // Also store by lowercase for case-insensitive lookups
            fields.put(field.getName().toLowerCase(), field);
        }
        
        log.info("Discovered {} unique fields in TransactionRecord", fields.size() / 2);
        return Collections.unmodifiableMap(fields);
    }

    /**
     * Initialize column name aliases for flexible mapping
     * This allows configuration files to use different naming conventions
     */
    private static Map<String, String> initializeColumnAliases() {
        Map<String, String> aliases = new HashMap<>();
        
        // Account aliases
        aliases.put("accountnumber", "customerAccount");
        aliases.put("account", "customerAccount");
        aliases.put("customer_account", "customerAccount");
        
        // GL Account aliases
        aliases.put("gl_account", "glAccount");
        aliases.put("glaccount", "glAccount");
        
        // Amount aliases
        aliases.put("amount", "tranAmount");
        aliases.put("transaction_amount", "tranAmount");
        aliases.put("tran_amount", "tranAmount");
        
        // Debit/Credit aliases
        aliases.put("debit_amount", "debitAmount");
        aliases.put("debitamount", "debitAmount");
        aliases.put("credit_amount", "creditAmount");
        aliases.put("creditamount", "creditAmount");
        
        // Date aliases
        aliases.put("transaction_date", "tranDate");
        aliases.put("tran_date", "tranDate");
        aliases.put("date", "tranDate");
        aliases.put("value_date", "valueDate");
        aliases.put("valuedate", "valueDate");
        
        // Type aliases
        aliases.put("transaction_type", "tranType");
        aliases.put("tran_type", "tranType");
        aliases.put("type", "tranType");
        
        // ID aliases
        aliases.put("transaction_id", "tranId");
        aliases.put("tran_id", "tranId");
        aliases.put("transactionid", "tranId");
        
        // Branch aliases
        aliases.put("branch_code", "branchCode");
        aliases.put("branchcode", "branchCode");
        aliases.put("branch", "branch");
        
        // Status aliases
        aliases.put("transaction_status", "tranStatus");
        aliases.put("tran_status", "tranStatus");
        aliases.put("status", "tranStatus");
        
        // Currency aliases
        aliases.put("account_currency", "accountCurrency");
        aliases.put("transaction_currency", "transactionCurrency");
        aliases.put("ref_currency", "refCurrency");
        
        // Reference aliases
        aliases.put("reference", "refNum");
        aliases.put("ref_num", "refNum");
        aliases.put("reference_number", "refNum");
        
        // Remarks aliases
        aliases.put("remarks", "tranRemarks");
        aliases.put("tran_remarks", "tranRemarks");
        aliases.put("transaction_remarks", "tranRemarks");
        aliases.put("narrative", "tranRemarks");
        
        // Particular aliases
        aliases.put("particular", "tranParticular");
        aliases.put("tran_particular", "tranParticular");
        aliases.put("transaction_particular", "tranParticular");
        aliases.put("description", "tranParticular");
        
        // SOL ID aliases
        aliases.put("sol_id", "solId");
        aliases.put("solid", "solId");
        
        // Rate aliases
        aliases.put("exchange_rate", "rate");
        aliases.put("exchangerate", "rate");
        
        // Additional aliases for new fields
        aliases.put("phone_number", "phoneNumber");
        aliases.put("phone", "phoneNumber");
        aliases.put("card_number", "cardNumber");
        aliases.put("card", "cardNumber");
        aliases.put("agent_code", "agentCode");
        aliases.put("agent", "agentCode");
        aliases.put("fee_amount", "feeAmount");
        aliases.put("fee", "feeAmount");
        aliases.put("commission_amount", "commissionAmount");
        aliases.put("commission", "commissionAmount");
        aliases.put("fx_amount", "fxAmount");
        aliases.put("fx", "fxAmount");

        // finResponseCode aliases
        aliases.put("finresponsecode", "finResponseCode");
        aliases.put("fin_response_code", "finResponseCode");
        aliases.put("finresponse", "finResponseCode");
        aliases.put("responsecode", "finResponseCode");

        // accountNumber alias (maps to dedicated accountNumber field)
        aliases.put("accountnumber", "accountNumber");
        aliases.put("account_number", "accountNumber");

        // Opening/Closing Balance aliases
        aliases.put("opening_balance", "openingBalance");
        aliases.put("openingbalance", "openingBalance");
        aliases.put("closing_balance", "closingBalance");
        aliases.put("closingbalance", "closingBalance");

        // Sender/Receiver Account aliases
        aliases.put("sender_account", "senderAccount");
        aliases.put("senderaccount", "senderAccount");
        aliases.put("sender", "senderAccount");
        aliases.put("receiver_account", "receiverAccount");
        aliases.put("receiveraccount", "receiverAccount");
        aliases.put("receiver", "receiverAccount");
        aliases.put("beneficiary_account", "receiverAccount");
        aliases.put("beneficiary", "receiverAccount");
        
        return Collections.unmodifiableMap(aliases);
    }

    /**
     * Get all available TransactionRecord field names
     * This is useful for documentation and validation
     */
    public Set<String> getAllAvailableColumns() {
        return TRANSACTION_RECORD_FIELDS.keySet().stream()
                .filter(key -> !key.equals(key.toLowerCase())) // Filter out lowercase duplicates
                .collect(Collectors.toSet());
    }

    /**
     * Resolve column name to canonical TransactionRecord field name
     * Handles aliases and case-insensitive matching
     */
    public String resolveColumnName(String columnName) {
        if (columnName == null || columnName.trim().isEmpty()) {
            return null;
        }
        
        String normalized = columnName.trim().toLowerCase();
        
        // Check if it's an alias
        if (COLUMN_ALIASES.containsKey(normalized)) {
            return COLUMN_ALIASES.get(normalized);
        }
        
        // Check if it exists directly
        if (TRANSACTION_RECORD_FIELDS.containsKey(normalized)) {
            // Return the original field name (not lowercase)
            return TRANSACTION_RECORD_FIELDS.get(normalized).getName();
        }
        return null;
    }

    /**
     * Validate that a column name maps to a valid TransactionRecord field
     */
    public boolean isValidColumn(String columnName) {
        return resolveColumnName(columnName) != null;
    }

    /**
     * Get the Java type of a TransactionRecord field
     * Useful for validation and type conversion
     */
    public Class<?> getColumnType(String columnName) {
        String resolved = resolveColumnName(columnName);
        if (resolved == null) {
            return null;
        }
        
        Field field = TRANSACTION_RECORD_FIELDS.get(resolved);
        return field != null ? field.getType() : null;
    }

    /**
     * Check if a column is a date/time field
     */
    public boolean isDateColumn(String columnName) {
        Class<?> type = getColumnType(columnName);
        return type != null && (
            type.equals(LocalDateTime.class) || 
            type.equals(Date.class) ||
            (type.equals(String.class) && columnName.toLowerCase().contains("date"))
        );
    }

    /**
     * Check if a column is a numeric field
     */
    public boolean isNumericColumn(String columnName) {
        Class<?> type = getColumnType(columnName);
        return type != null && (
            type.equals(BigDecimal.class) ||
            type.equals(Long.class) ||
            type.equals(Integer.class) ||
            type.equals(Double.class) ||
            type.equals(Float.class)
        );
    }

    /**
     * Check if a column is a boolean field
     */
    public boolean isBooleanColumn(String columnName) {
        Class<?> type = getColumnType(columnName);
        return type != null && (type.equals(Boolean.class) || type.equals(boolean.class));
    }

    /**
     * Get all string-type columns
     */
    public Set<String> getStringColumns() {
        return TRANSACTION_RECORD_FIELDS.values().stream()
                .filter(field -> field.getType().equals(String.class))
                .map(Field::getName)
                .collect(Collectors.toSet());
    }

    /**
     * Get all numeric columns
     */
    public Set<String> getNumericColumns() {
        return TRANSACTION_RECORD_FIELDS.values().stream()
                .filter(field -> 
                    field.getType().equals(BigDecimal.class) ||
                    field.getType().equals(Long.class) ||
                    field.getType().equals(Integer.class)
                )
                .map(Field::getName)
                .collect(Collectors.toSet());
    }

    /**
     * Get all date/time columns
     */
    public Set<String> getDateColumns() {
        return TRANSACTION_RECORD_FIELDS.values().stream()
                .filter(field -> 
                    field.getType().equals(LocalDateTime.class) ||
                    field.getType().equals(Date.class) ||
                    (field.getType().equals(String.class) && field.getName().toLowerCase().contains("date"))
                )
                .map(Field::getName)
                .collect(Collectors.toSet());
    }

    /**
     * Validate a map of columns against TransactionRecord
     * Returns list of invalid column names
     */
    public List<String> validateColumns(Map<String, ?> columns) {
        if (columns == null || columns.isEmpty()) {
            return Collections.emptyList();
        }
        
        return columns.keySet().stream()
                .filter(colName -> !isValidColumn(colName))
                .collect(Collectors.toList());
    }

    /**
     * Get field metadata for a column
     */
    public ColumnMetadata getColumnMetadata(String columnName) {
        String resolved = resolveColumnName(columnName);
        if (resolved == null) {
            return null;
        }
        
        Field field = TRANSACTION_RECORD_FIELDS.get(resolved);
        if (field == null) {
            return null;
        }
        
        return ColumnMetadata.builder()
                .fieldName(field.getName())
                .fieldType(field.getType())
                .isString(field.getType().equals(String.class))
                .isNumeric(isNumericColumn(resolved))
                .isDate(isDateColumn(resolved))
                .isBoolean(isBooleanColumn(resolved))
                .build();
    }

    /**
     * Generate documentation of all available columns
     */
    public String generateColumnDocumentation() {
        StringBuilder doc = new StringBuilder();
        doc.append("Available TransactionRecord Columns:\n");
        doc.append("=====================================\n\n");
        
        doc.append("String Columns:\n");
        getStringColumns().stream().sorted().forEach(col -> 
            doc.append("  - ").append(col).append("\n")
        );
        
        doc.append("\nNumeric Columns:\n");
        getNumericColumns().stream().sorted().forEach(col -> 
            doc.append("  - ").append(col).append("\n")
        );
        
        doc.append("\nDate Columns:\n");
        getDateColumns().stream().sorted().forEach(col -> 
            doc.append("  - ").append(col).append("\n")
        );
        
        return doc.toString();
    }

    /**
     * Metadata about a TransactionRecord column
     */
    @lombok.Data
    @lombok.Builder
    public static class ColumnMetadata {
        private String fieldName;
        private Class<?> fieldType;
        private boolean isString;
        private boolean isNumeric;
        private boolean isDate;
        private boolean isBoolean;
    }
}
