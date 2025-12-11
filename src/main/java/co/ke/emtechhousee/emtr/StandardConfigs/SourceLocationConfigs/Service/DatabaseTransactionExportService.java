package co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Service;

import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Repository.*;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.*;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.enums.SourceType;
import co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileConfig.ReconFileConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.repository.*;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.*;
import co.ke.emtechhousee.emtr.exceptions.custom.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.*;
import java.time.LocalDate;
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
    public void processAndExportDatabaseTransactions(Long sourceLocationId, String date) {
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
            log.info("Starting transaction export for source location ID: {} with date: {}", sourceLocationId, date);
            // Query database and get results
            List<TransactionRecord> transactions = queryDatabase(sourceLocation, date);
            // Generate filename with date
            String filename = generateFilename(fileConfig, date);
            // Write to Excel file
            String fullPath = Paths.get(sourceLocation.getLocalPath(), filename).toString();
            writeToExcelFile(transactions, fullPath);
            log.info("Successfully exported {} transactions to {}", transactions.size(), fullPath);
        } catch (Exception e) {
            log.error("Error processing transactions for source location ID: {} with date: {}", sourceLocationId, date, e);
            throw new ResourceValidationException("Failed to export transactions");
        }
    }

    /**
     * Query database and retrieve transaction records
     */
    private List<TransactionRecord> queryDatabase(SourceLocation sourceLocation, String date) throws SQLException {
        String dbType = sourceLocation.getDatabaseType().toUpperCase();
        // ---- JDBC path (MySQL, Postgres, Oracle, SQLServer) ----
        String url = buildJdbcUrl(sourceLocation);
        log.info("Connecting to {} database: {}", dbType, sourceLocation.getHostname());
        String query = sourceLocation.getQuery(); // Assume query has placeholder like "SELECT * FROM imtb2c WHERE date = ?"
        try (Connection conn = DriverManager.getConnection(
                url,
                sourceLocation.getUsername(),
                sourceLocation.getPassword());
             PreparedStatement pstmt = conn.prepareStatement(query)) {
            pstmt.setString(1, date); // Inject date safely as first parameter
            try (ResultSet rs = pstmt.executeQuery()) {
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
            default -> 3306;
        };
    }

    /**
     * Generate filename based on file config
     */
    private String generateFilename(FileConfig fileConfig, String date) {
        String baseName = fileConfig.getFileName();
        String dateFormat = fileConfig.getFileDateFormat();
        String extension = fileConfig.getFileExtension();
        StringBuilder filename = new StringBuilder(baseName);
        // Add date if format is specified
        if (dateFormat != null && !dateFormat.isEmpty()) {
            DateTimeFormatter formatter = DateTimeFormatter.ofPattern(dateFormat);
            // Parse the input date and format it
            LocalDate localDate = LocalDate.parse(date); // Parse as YYYY-MM-DD
            LocalDateTime parsedDate = localDate.atStartOfDay(); // Add 00:00:00
            String dateStr = parsedDate.format(formatter);
            filename.append(dateStr);
        }
        // Add extension
        filename.append(extension);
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