package co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Service;

import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Repository.*;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.*;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.enums.SourceType;
import co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileConfig.ReconFileConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.repository.*;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.*;
import co.ke.emtechhousee.emtr.exceptions.custom.*;
import com.mongodb.client.*;
import com.mongodb.client.model.Filters;
import com.mongodb.MongoClientSettings;
import com.mongodb.ServerAddress;
import com.mongodb.MongoCredential;
import com.mongodb.client.MongoClients;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.bson.types.ObjectId;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class DatabaseTransactionExportService {
    private final SourceLocationRepository sourceLocationRepository;
    private final FileConfigRepository fileConfigRepository;

    /**
     * Main method to process DATABASE source type configurations
     */
    @Transactional
    public void processAndExportTransactions(Long sourceLocationId) {
        try {
            // Fetch source location configuration
            SourceLocation sourceLocation = sourceLocationRepository.findById(sourceLocationId)
                    .orElseThrow(() -> new ResourceNotFoundException("Source location not found: " + sourceLocationId));
            // Validate source type
            if (!sourceLocation.getSourceType().name().equalsIgnoreCase("DATABASE")) {
                throw new ResourceValidationException("Source type must be DATABASE");
            }
            // Fetch file configuration
            Long fileConfigId = sourceLocation.getReconFileConfig().getId();
            FileConfig fileConfig = fileConfigRepository.findById(fileConfigId)
                    .orElseThrow(() -> new ResourceNotFoundException("File config not found: " + fileConfigId));
            log.info("Starting transaction export for source location ID: {}", sourceLocationId);
            // Query database and get results
            List<TransactionRecord> transactions = queryDatabase(sourceLocation);
            // Generate filename with date
            String filename = generateFilename(fileConfig);
            // Write to Excel file
            String fullPath = Paths.get(sourceLocation.getLocalPath(), filename).toString();
            writeToExcelFile(transactions, fullPath);
            log.info("Successfully exported {} transactions to {}", transactions.size(), fullPath);
        } catch (Exception e) {
            log.error("Error processing transactions for source location ID: {}", sourceLocationId, e);
            throw new ResourceValidationException("Failed to export transactions");
        }
    }

    /**
     * Query database and retrieve transaction records
     */
    private List<TransactionRecord> queryDatabase(SourceLocation sourceLocation) throws SQLException {
        String dbType = sourceLocation.getDatabaseType().toUpperCase();
        if ("MONGODB".equals(dbType)) {
            return queryMongoDB(sourceLocation);
        }
        // ---- JDBC path (MySQL, Postgres, Oracle, SQLServer) ----
        String url = buildJdbcUrl(sourceLocation);
        log.info("Connecting to {} database: {}", dbType, sourceLocation.getHostname());
        try (Connection conn = DriverManager.getConnection(
                url,
                sourceLocation.getUsername(),
                sourceLocation.getPassword());
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sourceLocation.getQuery())) {
            ResultSetMetaData metaData = rs.getMetaData();
            int columnCount = metaData.getColumnCount();
            // Extract column names
            List<String> columnNames = new ArrayList<>();
            for (int i = 1; i <= columnCount; i++) {
                columnNames.add(metaData.getColumnName(i));
            }
            // Extract rows
            List<TransactionRecord> records = new ArrayList<>();
            while (rs.next()) {
                List<Object> rowData = new ArrayList<>();
                for (int i = 1; i <= columnCount; i++) {
                    rowData.add(rs.getObject(i));
                }
                records.add(new TransactionRecord(columnNames, rowData));
            }
            log.info("Retrieved {} records from {} database", records.size(), dbType);
            return records;
        }
    }

    /**
     * Query MongoDB and retrieve transaction records
     */
    private List<TransactionRecord> queryMongoDB(SourceLocation sourceLocation) {
        String dbName = sourceLocation.getDatabaseName();
        String collectionName = sourceLocation.getCollectionName();
        if (collectionName == null || collectionName.isEmpty()) {
            throw new ResourceValidationException("collection_name is required for MongoDB");
        }
        String host = sourceLocation.getHostname();
        int port = sourceLocation.getPort() != null ? sourceLocation.getPort() : 27017;
        String username = sourceLocation.getUsername();
        String password = sourceLocation.getPassword();
        String authDb = Optional.ofNullable(sourceLocation.getAuthDatabase()).orElse("admin");
        // Build credential if provided
        MongoCredential credential = null;
        if (username != null && !username.isEmpty() && password != null && !password.isEmpty()) {
            credential = MongoCredential.createScramSha256Credential(username, authDb, password.toCharArray());
        }
        // Build settings safely (handles special chars in password)
        MongoClientSettings.Builder settingsBuilder = MongoClientSettings.builder()
                .applyToClusterSettings(b -> b.hosts(List.of(new ServerAddress(host, port))));
        if (credential != null) {
            settingsBuilder.credential(credential);
        }
        MongoClientSettings settings = settingsBuilder.build();
        try (MongoClient mongoClient = MongoClients.create(settings)) {
            MongoDatabase database = mongoClient.getDatabase(dbName);
            MongoCollection<Document> collection = database.getCollection(collectionName);
            // Query field contains JSON filter, e.g. {} or {"status": "active"}
            String queryJson = Optional.ofNullable(sourceLocation.getQuery()).orElse("{}");
            Bson filter = Document.parse(queryJson);
            FindIterable<Document> iterable = collection.find(filter);
            List<Document> docs = iterable.into(new ArrayList<>());
            // Dynamically collect all keys (supports nested documents with dot notation)
            Set<String> keys = new LinkedHashSet<>();
            for (Document doc : docs) {
                addKeysRecursively(doc, "", keys);
            }
            List<String> columnNames = new ArrayList<>(keys);
            // Build records
            List<TransactionRecord> records = new ArrayList<>();
            for (Document doc : docs) {
                List<Object> row = new ArrayList<>();
                for (String key : columnNames) {
                    row.add(getNestedValue(doc, key));
                }
                records.add(new TransactionRecord(columnNames, row));
            }
            log.info("Retrieved {} MongoDB documents from collection {}", records.size(), collectionName);
            return records;
        }
    }

    private void addKeysRecursively(Document doc, String prefix, Set<String> keys) {
        doc.forEach((k, v) -> {
            String key = prefix.isEmpty() ? k : prefix + "." + k;
            keys.add(key);
            if (v instanceof Document subDoc) {
                addKeysRecursively(subDoc, key, keys);
            }
            // Lists/arrays are kept as single column → value.toString() later
        });
    }

    private Object getNestedValue(Document doc, String key) {
        if (!key.contains(".")) {
            return doc.get(key);
        }
        String[] parts = key.split("\\.");
        Object current = doc;
        for (String part : parts) {
            if (current instanceof Document) {
                current = ((Document) current).get(part);
            } else {
                return null;
            }
        }
        return current;
    }

    /**
     * Build JDBC connection URL
     */
    private String buildJdbcUrl(SourceLocation sourceLocation) {
        String dbType = sourceLocation.getDatabaseType().toUpperCase();
        String hostname = sourceLocation.getHostname();
        int port = sourceLocation.getPort() != null ? sourceLocation.getPort() : getDefaultPort(dbType);
        String dbName = Optional.ofNullable(sourceLocation.getDatabaseName()).orElse("");
        return switch (dbType) {
            case "MYSQL" -> String.format(
                    "jdbc:mysql://%s:%d/%s?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC",
                    hostname, port, dbName);
            case "POSTGRESQL" -> String.format("jdbc:postgresql://%s:%d/%s", hostname, port, dbName);
            case "ORACLE" -> // SID format; for service name use @//%s:%d/%s
                    String.format("jdbc:oracle:thin:@%s:%d:%s", hostname, port, dbName);
            case "SQLSERVER" -> String.format(
                    "jdbc:sqlserver://%s:%d;databaseName=%s;encrypt=false;trustServerCertificate=true",
                    hostname, port, dbName);
            default -> throw new ResourceValidationException("Unsupported JDBC database type: " + dbType);
        };
    }

    /**
     * Get default port for database type
     */
    private int getDefaultPort(String dbType) {
        return switch (dbType.toUpperCase()) {
            case "MYSQL" -> 3306;
            case "POSTGRESQL" -> 5432;
            case "ORACLE" -> 1521;
            case "SQLSERVER" -> 1433;
            case "MONGODB" -> 27017;
            default -> 3306;
        };
    }

    /**
     * Generate filename based on file config
     */
    private String generateFilename(FileConfig fileConfig) {
        String baseName = fileConfig.getFileName();
        String dateFormat = fileConfig.getFileDateFormat();
        String extension = fileConfig.getFileExtension().name().toLowerCase();
        StringBuilder filename = new StringBuilder(baseName);
        // Add date if format is specified
        if (dateFormat != null && !dateFormat.isEmpty()) {
            DateTimeFormatter formatter = DateTimeFormatter.ofPattern(dateFormat);
            String dateStr = LocalDateTime.now().format(formatter);
            filename.append("_").append(dateStr);
        }
        // Add extension
        filename.append(".").append(extension);
        return filename.toString();
    }

    /**
     * Write transaction records to Excel file
     */
    private void writeToExcelFile(List<TransactionRecord> records, String filepath) throws IOException {
        if (records.isEmpty()) {
            log.warn("No records to write");
            return;
        }
        // Ensure directory exists
        Path path = Paths.get(filepath);
        Files.createDirectories(path.getParent());
        try (Workbook workbook = new XSSFWorkbook();
             FileOutputStream fileOut = new FileOutputStream(filepath)) {
            Sheet sheet = workbook.createSheet("Transactions");
            // Create header style
            CellStyle headerStyle = createHeaderStyle(workbook);
            CellStyle dateStyle = createDateStyle(workbook);
            // Write header row
            Row headerRow = sheet.createRow(0);
            List<String> columnNames = records.get(0).getColumnNames();
            for (int i = 0; i < columnNames.size(); i++) {
                Cell cell = headerRow.createCell(i);
                cell.setCellValue(columnNames.get(i));
                cell.setCellStyle(headerStyle);
            }
            // Write data rows
            for (int i = 0; i < records.size(); i++) {
                Row row = sheet.createRow(i + 1);
                List<Object> rowData = records.get(i).getRowData();
                for (int j = 0; j < rowData.size(); j++) {
                    Cell cell = row.createCell(j);
                    Object value = rowData.get(j);
                    setCellValue(cell, value, dateStyle);
                }
            }
            // Auto-size columns
            for (int i = 0; i < columnNames.size(); i++) {
                sheet.autoSizeColumn(i);
            }
            workbook.write(fileOut);
            log.info("Excel file written successfully: {}", filepath);
        }
    }

    /**
     * Set cell value based on data type
     */
    private void setCellValue(Cell cell, Object value, CellStyle dateStyle) {
        if (value == null) {
            cell.setCellValue("");
        } else if (value instanceof String) {
            cell.setCellValue((String) value);
        } else if (value instanceof Number) {
            cell.setCellValue(((Number) value).doubleValue());
        } else if (value instanceof Boolean) {
            cell.setCellValue((Boolean) value);
        } else if (value instanceof java.sql.Date || value instanceof java.util.Date) {
            cell.setCellValue((java.util.Date) value);
            cell.setCellStyle(dateStyle);
        } else if (value instanceof Timestamp) {
            cell.setCellValue(new java.util.Date(((Timestamp) value).getTime()));
            cell.setCellStyle(dateStyle);
        } else if (value instanceof ObjectId) {
            cell.setCellValue(value.toString());
        } else if (value instanceof Collection<?> || value instanceof Map<?, ?>) {
            cell.setCellValue(value.toString());
        } else {
            cell.setCellValue(value.toString());
        }
    }

    /**
     * Create header cell style
     */
    private CellStyle createHeaderStyle(Workbook workbook) {
        CellStyle style = workbook.createCellStyle();
        Font font = workbook.createFont();
        font.setBold(true);
        font.setFontHeightInPoints((short) 12);
        style.setFont(font);
        style.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        style.setBorderBottom(BorderStyle.THIN);
        style.setBorderTop(BorderStyle.THIN);
        style.setBorderLeft(BorderStyle.THIN);
        style.setBorderRight(BorderStyle.THIN);
        return style;
    }

    /**
     * Create date cell style
     */
    private CellStyle createDateStyle(Workbook workbook) {
        CellStyle style = workbook.createCellStyle();
        CreationHelper createHelper = workbook.getCreationHelper();
        style.setDataFormat(createHelper.createDataFormat().getFormat("yyyy-mm-dd hh:mm:ss"));
        return style;
    }

    /**
     * Inner class to hold transaction record data
     */
    @lombok.Data
    @lombok.AllArgsConstructor
    private static class TransactionRecord {
        private List<String> columnNames;
        private List<Object> rowData;
    }
}