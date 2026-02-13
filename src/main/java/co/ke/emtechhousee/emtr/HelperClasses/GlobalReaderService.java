package co.ke.emtechhousee.emtr.HelperClasses;

import com.opencsv.CSVReader;
import com.opencsv.exceptions.CsvValidationException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;

import java.io.*;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.*;
@Service
@Slf4j
@RequiredArgsConstructor


public class GlobalReaderService {

    public <T> List<T> readFile(int index,String filePath, String fileExtension, String headers, String delimiter, Map<String, String> headerMapping, int start, Class<T> entityClass) throws IOException {
        FileType fileType = determineFileType(fileExtension);
        List<T> result;

        switch (fileType) {
            case CSV:
                result = readCSVFile(filePath, headers, delimiter, headerMapping, start, entityClass);
                break;
            case TXT:
                result = readDelimitedFile(filePath, headers, delimiter, headerMapping, start, entityClass);
                break;
            case XLS:
            case XLSX:
                result = readExcel(index,filePath, headers, headerMapping,start, entityClass, fileType == FileType.XLSX);

                break;
            default:
                log.warn("File type not fully supported: {}", fileType);
                throw new IllegalArgumentException("Unsupported file type: " + fileExtension);
        }

        return result;
    }

    // Helper method to determine the file type
    private FileType determineFileType(String fileExtension) {
        switch (fileExtension.toLowerCase()) {
            case "csv":
                return FileType.CSV;
            case "xls":
                return FileType.XLS;
            case "xlsx":
                return FileType.XLSX;
            case "txt":
                return FileType.TXT;
            case "doc":
            case "docx":
                return FileType.DOCX;
            case "pdf":
                return FileType.PDF;
            case "html":
            case "htm":
                return FileType.HTML;
            default:
                throw new IllegalArgumentException("Unsupported file extension: " + fileExtension);
        }
    }

    private <T> List<T> readCSVFile(String filePath, String headers, String delimiter, Map<String, String> headerMapping, int start, Class<T> entityClass) throws IOException {
        List<T> results = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new FileReader(filePath))) {
            String line;
            boolean headerParsed = false;
            Map<Integer, String> columnIndexToField = null;
            int currentLine = 1;

            while ((line = reader.readLine()) != null) {
                // Skip lines before start, empty lines, or metadata
                if (currentLine < start || line.trim().isEmpty() ||
                        line.startsWith("[STARTDATA]") || line.startsWith("[ENDDATA]") ||
                        line.startsWith("Number of records")) {
                    log.debug("Skipping line {}: {}", currentLine, line);
                    currentLine++;
                    continue;
                }

                String[] row = line.split(delimiter, -1); // Preserve empty fields

                // Parse header at start line
                if (currentLine == start && !headerParsed) {
                    columnIndexToField = mapHeaderToField(row, headers, headerMapping, delimiter);
                    log.info("Header parsed at line {}, column mappings: {}", start, columnIndexToField);
                    headerParsed = true;
                    currentLine++;
                    continue;
                }

                // Process data rows after header
                if (headerParsed) {
                    // Validate row has enough columns
                    if (row.length < columnIndexToField.size()) {
                        log.warn("Skipping invalid row at line {}: too few columns (expected {}, got {}). Row: {}",
                                currentLine, columnIndexToField.size(), row.length, line);
                        currentLine++;
                        continue;
                    }

                    try {
                        T entity = mapRowToEntity(row, columnIndexToField, entityClass);
                        results.add(entity);
                        log.debug("Mapped row at line {} to entity: {}", currentLine, entity);
                    } catch (Exception e) {
                        log.warn("Failed to map row at line {}: {}. Error: {}", currentLine, line, e.getMessage());
                    }
                }
                currentLine++;
            }

            if (!headerParsed) {
                log.warn("No header found at specified start line: {}", start);
                throw new IOException("No header found at line " + start);
            }
        }
        log.info("Read {} records from file: {}", results.size(), filePath);
        return results;
    }

    private <T> List<T> readDelimitedFile(String filePath, String headers, String delimiter, Map<String, String> headerMapping, int start, Class<T> entityClass) throws IOException {
        List<T> results = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new FileReader(filePath))) {
            String line;
            boolean headerParsed = false;
            Map<Integer, String> columnIndexToField = null;
            int currentLine = 1;

            while ((line = reader.readLine()) != null) {
                // Handle OPNBAL and CLSBAL lines
                if (line.contains("OPNBAL") || line.contains("CLSBAL")) {
                    continue; // Skip saving as entity
                }

                if (currentLine < start) {
                    currentLine++;
                    continue;
                }

                String[] row = line.split(delimiter);

                if (currentLine == start && !headerParsed) {
                    columnIndexToField = mapHeaderToField(row, headers, headerMapping, delimiter);
                    log.info("Header parsed at line {}, column mappings: {}", start, columnIndexToField);
                    headerParsed = true;
                } else if (headerParsed) {
                    T entity = mapRowToEntity(row, columnIndexToField, entityClass);
                    results.add(entity);
                }
                currentLine++;
            }

            if (!headerParsed) {
                log.warn("No header found at specified start line: {}", start);
                throw new IOException("No header found at line " + start);
            }
        }
        return results;
    }




    private <T> List<T> readExcel(int index,String filePath, String headers, Map<String, String> headerMapping, int start, Class<T> entityClass, boolean isXlsx) throws IOException {
        List<T> results = new ArrayList<>();
        try (InputStream inputStream = new FileInputStream(new File(filePath));
             Workbook workbook = isXlsx ? new XSSFWorkbook(inputStream) : new HSSFWorkbook(inputStream)) {

            Sheet sheet = workbook.getSheetAt(index);

            Row headerRow = sheet.getRow(start);

            Map<Integer, String> columnIndexToField = null;
            if (headerRow != null) {
                // Get actual headers from Excel
                List<String> actualHeaders = new ArrayList<>();
                for (Cell cell : headerRow) {
                    String headerValue = getCellValueAsString(cell);
                    actualHeaders.add(headerValue);
                }
                log.info("Actual Excel headers: {}", actualHeaders);

                // Create mapping between Excel columns and entity fields
                columnIndexToField = new HashMap<>();
                for (int i = 0; i < headerRow.getLastCellNum(); i++) {
                    Cell cell = headerRow.getCell(i);
                    if (cell != null) {
                        String headerValue = getCellValueAsString(cell);
                        String fieldName = headerMapping.get(headerValue.trim());
                        if (fieldName != null) {
                            columnIndexToField.put(i, fieldName);
                            //log.info("Mapped column {} ('{}') to field '{}'", i, headerValue, fieldName);
                        }
                    }
                }
            }

            // Start reading data from the row after headers
            for (int rowNum = start + 1; rowNum <= sheet.getLastRowNum(); rowNum++) {
                Row row = sheet.getRow(rowNum);
                if (row != null) {
                    try {
                        T entity = entityClass.getDeclaredConstructor().newInstance();

                        for (Map.Entry<Integer, String> entry : columnIndexToField.entrySet()) {
                            Cell cell = row.getCell(entry.getKey());
                            if (cell != null) {
                                String fieldName = entry.getValue();
                                Field field = entityClass.getDeclaredField(fieldName);
                                field.setAccessible(true);

                                Object value = getCellValue(cell, field.getType());
                                if (value != null) {
                                    field.set(entity, value);
                                }
                            }
                        }
                        // Manually set telcom and reconDate
                        setFieldValue(entity, "telcom", HeaderMappingConfig.defaultTelcom);
                        setFieldValue(entity, "reconDate", HeaderMappingConfig.defaultReconDate);
                        setFieldValue(entity, "type", HeaderMappingConfig.defaultType);

                        results.add(entity);
                    } catch (Exception e) {
                        log.error("Error processing row {}: {}", row.getRowNum(), e.getMessage());
                    }
                }
            }
        }
        return results;
    }

    private String getCellValueAsString(Cell cell) {
        if (cell == null) return "";

        CellType cellType = cell.getCellType();
        
        // Handle formula cells by getting their cached result type
        if (cellType == CellType.FORMULA) {
            cellType = cell.getCachedFormulaResultType();
        }

        switch (cellType) {
            case STRING:
                return cell.getStringCellValue();
            case NUMERIC:
                if (DateUtil.isCellDateFormatted(cell)) {
                    return cell.getDateCellValue().toString();
                }
                // Avoid exponential notation by using BigDecimal
                double numericValue = cell.getNumericCellValue();
                // Check if it's a whole number
                if (Math.abs(numericValue - Math.round(numericValue)) < 0.0000001) {
                    return new BigDecimal(numericValue).toBigInteger().toString();
                } else {
                    return new BigDecimal(numericValue).stripTrailingZeros().toPlainString();
                }
            case BOOLEAN:
                return String.valueOf(cell.getBooleanCellValue());
            default:
                return "";
        }
    }
    private Object getCellValue(Cell cell, Class<?> fieldType) {
        if (cell == null) return null;

        try {
            switch (cell.getCellType()) {
                case STRING:
                    String value = cell.getStringCellValue().trim();
                    if (fieldType == Double.class || fieldType == double.class) {
                        return parseDouble(value);
                    } else if (fieldType == LocalDate.class || fieldType == LocalDateTime.class || fieldType == Date.class) {
                        return parseDate(value, fieldType);
                    }
                    return value;

                case NUMERIC:
                    if (DateUtil.isCellDateFormatted(cell)) {
                        // Handle dates in Excel
                        if (fieldType == LocalDate.class) {
                            return cell.getLocalDateTimeCellValue().toLocalDate();
                        } else if (fieldType == LocalDateTime.class) {
                            return cell.getLocalDateTimeCellValue();
                        } else if (fieldType == Date.class) {
                            return cell.getDateCellValue();
                        }
                    } else {
                        double numericValue = cell.getNumericCellValue();
                        if (fieldType == Double.class || fieldType == double.class) {
                            return numericValue;
                        } else if (fieldType == Integer.class || fieldType == int.class) {
                            return (int) numericValue;
                        } else if (fieldType == Long.class || fieldType == long.class) {
                            return (long) numericValue;
                        }
                        return numericValue;
                    }

                case BOOLEAN:
                    return fieldType == Boolean.class || fieldType == boolean.class ? cell.getBooleanCellValue() : null;

                case FORMULA:
                    try {
                        return cell.getStringCellValue();
                    } catch (Exception e) {
                        return cell.getNumericCellValue();
                    }

                default:
                    return null;
            }
        } catch (Exception e) {
            log.error("Error getting cell value: {}", e.getMessage());
            return null;
        }
    }



    // Maps header row to entity fields using header mappings
    private Map<Integer, String> mapHeaderToField(String[] headerRow, String headers, Map<String, String> headerMapping, String delimiter) {
        List<String> headerList = Arrays.asList(headers.split(delimiter));
        Map<Integer, String> columnIndexToField = new HashMap<>();

        for (int i = 0; i < headerRow.length; i++) {
            String header = headerRow[i].trim();
            if (headerList.contains(header)) {
                columnIndexToField.put(i, headerMapping.get(header));
            }
        }
        return columnIndexToField;
    }

    private <T> T mapRowToEntity(String[] row, Map<Integer, String> columnIndexToField, Class<T> entityClass) {
        try {
            T entity = entityClass.getDeclaredConstructor().newInstance();

            // Log the entire row data to see what you're working with
            // log.info("Processing row: {}", Arrays.toString(row));

            for (Map.Entry<Integer, String> entry : columnIndexToField.entrySet()) {
                int index = entry.getKey();
                String fieldName = entry.getValue();

                // Ensure the row has enough columns before attempting to access
                if (index < row.length) {
                    String value = row[index].trim();  // Trim the value to remove extra spaces

                    // Only set the field value if it is not null or empty
                    if (value != null && !value.isEmpty()) {
                        // Log the field and the value being set
                        // log.info("Setting field: '{}' with value: '{}'", fieldName, value);

                        // Set the field value
                        setFieldValue(entity, fieldName, value);
                    } else {
                        // Log that the value is empty or null, so it is skipped
//                        log.warn("Skipping field '{}' because the value is empty or null", fieldName);
                    }
                } else if (fieldName != null){
//                    log.warn("Row has missing column at index {} for field '{}'", index, fieldName);
                }
            }
            // Manually set telcom and reconDate
            setFieldValue(entity, "telcom", HeaderMappingConfig.defaultTelcom);
            setFieldValue(entity, "reconDate", HeaderMappingConfig.defaultReconDate);
            setFieldValue(entity, "type", HeaderMappingConfig.defaultType);

            return entity;
        } catch (Exception e) {
            log.error("Error mapping row to entity: ", e);
            return null;
        }
    }



    private <T> void setFieldValue(T entity, String fieldName, Object value) throws Exception {
        if (fieldName == null || fieldName.isEmpty()) {
//            log.warn("Field name is null or empty, skipping setting value");
            return;
        }

        if (value != null) {
            Field field = entity.getClass().getDeclaredField(fieldName);
            field.setAccessible(true);

            // Convert the value based on the field type
            if (field.getType() == LocalDate.class && value instanceof String) {
                value = parseDate((String) value, LocalDate.class);
            } else if (field.getType() == LocalDateTime.class && value instanceof String) {
                value = parseDate((String) value, LocalDateTime.class);
            } else if (field.getType() == Date.class && value instanceof String) {
                value = parseDate((String) value, Date.class);
            } else if (field.getType() == Double.class && value instanceof String) {
                value = parseDouble((String) value);
            }

            if (value != null) {
                field.set(entity, value);
                //log.info("Successfully set field '{}' with value '{}'", fieldName, value);
            }

            else {
//                log.warn("Parsed value is null for field '{}', skipping assignment", fieldName);
            }
        }
    }
    private Object parseDate(String value, Class<?> fieldType) {
        if (value == null || value.trim().isEmpty()) return null;

        // Step 1: Clean the value before parsing
        value = value.replaceAll("[\"\\t\\r\\n]", "").trim();

        List<String> dateFormats = Arrays.asList(
                "yyyy-MM-dd", "dd-MM-yyyy", "MM/dd/yyyy", "yyyy/MM/dd",
                "yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd HH:mm:ss.S", "yyyy-MM-dd HH:mm:ss.SS", "yyyy-MM-dd HH:mm:ss.SSS",
                "yyyy-MM-dd'T'HH:mm:ss", "dd-MM-yyyy HH:mm:ss",
                "yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd'T'HH:mm:ss", "dd-MM-yyyy HH:mm:ss",
                "dd-MMM-yy", "dd/MM/yyyy", "MM-dd-yyyy", "dd MMM yyyy",
                "MMM dd, yyyy", "EEE, MMM dd yyyy", "yyyyMMdd", "yyyy.MM.dd",
                "dd.MM.yyyy", "yyyy-MM-dd'T'HH:mm:ss.SSS", "EEE, dd MMM yyyy HH:mm:ss z",
                "EEE MMM dd HH:mm:ss z yyyy", "dd MMM yyyy HH:mm:ss",
                "dd-MMM-yyyy HH:mm:ss", "yyyy/MM/dd HH:mm:ss", "MMM dd yyyy HH:mm:ss",
                "dd.MM.yy", "yyyy-MM", "yyyy", "dd-MMM-yy hh.mm.ss.SSSSSSSSS a",
                "dd-MMM-yyyy", "dd-MMM-yy HH.mm.ss.SSSSSSSSS a",
                "dd-MMM-yyyy HH.mm.ss.SSSSSSSSS a", "dd-MMM-yy HH.mm.ss a",
                "dd-MMM-yyyy HH.mm.ss a", "dd-MMM-yyyy HH:mm:ss.SSS",
                "dd-MMM-yyyy'T'HH:mm:ss.SSS'Z'",
                "dd-MMM-yy hh.mm.ss.nnnnnnnnn a",
                "dd-MMM-yy HH.mm.ss.nnnnnnnnn a"
        );

        for (String format : dateFormats) {
            try {
                if (fieldType == LocalDate.class) {
                    return LocalDate.parse(value, DateTimeFormatter.ofPattern(format, Locale.ENGLISH));
                } else if (fieldType == LocalDateTime.class) {
                    return LocalDateTime.parse(value, DateTimeFormatter.ofPattern(format, Locale.ENGLISH));
                } else if (fieldType == Date.class) {
                    return new SimpleDateFormat(format, Locale.ENGLISH).parse(value);
                }
            } catch (Exception e) {
                log.debug("Failed to parse date '{}' using format '{}'", value, format);
            }
        }

        log.warn("Unable to parse date '{}' for field type '{}'", value, fieldType.getSimpleName());
        return null;
    }

    private Double parseDouble(Object input) {
        if (input == null) {
            log.warn("Input is null, returning null.");
            return null;
        }

        // Step 1: If the input is already a Double, convert it to a positive value
        if (input instanceof Double) {
            Double doubleValue = (Double) input;
            return Math.abs(doubleValue); // Convert to positive
        }

        // Step 2: If the input is a String, process it
        String value = input.toString().trim();

        // Return null for empty strings
        if (value.isEmpty()) {
            //log.warn("Input is an empty string, returning null.");
            return null;
        }

        // Step 3: Remove unnecessary characters except digits, decimal points, scientific notation, and signs
        value = value.replaceAll("[^0-9eE.,\\-+()]", "");

        // Step 4: Handle numbers enclosed in parentheses (negative values)
        if (value.startsWith("(") && value.endsWith(")")) {
            value = value.substring(1, value.length() - 1);
        }

        // Step 5: Remove leading negative sign (treat "-123" as "123")
        if (value.startsWith("-")) {
            value = value.substring(1);
        }

        // Step 6: Remove commas
        value = value.replace(",", "");

        // Step 7: Extract the first valid number, including scientific notation
        String regex = "\\d*\\.?\\d+(e[-+]?\\d+)?";
        java.util.regex.Pattern pattern = java.util.regex.Pattern.compile(regex);
        java.util.regex.Matcher matcher = pattern.matcher(value);

        if (matcher.find()) {
            String numericPart = matcher.group();

            // Step 8: Convert the extracted value to Double
            try {
                Double result = Double.valueOf(numericPart);
//                log.info("Parsed value: '{}' from input: '{}'", result, input);
                return result;
            } catch (NumberFormatException e) {
                log.error("Failed to parse double after extraction: '{}'", numericPart);
                return null;
            }
        }

        // If no valid number is found, log and return null
        log.warn("No valid number found in input: '{}'", value);
        return null;
    }




}

