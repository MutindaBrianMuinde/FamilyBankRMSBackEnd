package co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Service;

import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Repository.*;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.*;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.repository.*;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.*;
import co.ke.emtechhousee.emtr.exceptions.custom.*;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.xml.XmlMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.FileOutputStream;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class ApiTransactionExportService {
    private final SourceLocationRepository sourceLocationRepository;
    private final FileConfigRepository fileConfigRepository;
    private final RestTemplate restTemplate = new RestTemplate();    
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final XmlMapper xmlMapper = new XmlMapper();

    /**
     * Main method to process API source type configurations
     */
    @Transactional
    public void processAndExportApiTransactions(Long sourceLocationId, String date) {
        try {
            SourceLocation sourceLocation = sourceLocationRepository.findById(sourceLocationId)
                    .orElseThrow(() -> new ResourceNotFoundException("Source location not found: " + sourceLocationId));
            if (!sourceLocation.getSourceType().name().equalsIgnoreCase("API")) {
                throw new ResourceValidationException("Source type must be API");
            }
            Long fileConfigId = sourceLocation.getReconFileConfig().getId();
            FileConfig fileConfig = fileConfigRepository.findById(fileConfigId)
                    .orElseThrow(() -> new ResourceNotFoundException("File config not found: " + fileConfigId));
            log.info("Starting transaction export for source location ID: {} with date: {}", sourceLocationId, date);
            List<TransactionRecord> transactions = fetchFromApi(sourceLocation, date);
            String filename = generateFilename(fileConfig, date);
            String fullPath = Paths.get(sourceLocation.getLocalPath(), filename).toString();
            writeToExcelFile(transactions, fullPath);
            log.info("Successfully exported {} transactions to {}", transactions.size(), fullPath);
        } catch (Exception e) {
            log.error("Error processing transactions for source location ID: {} with date: {}", sourceLocationId, date, e);
            throw new ResourceValidationException("Failed to export transactions");
        }
    }

    private List<TransactionRecord> fetchFromApi(SourceLocation sourceLocation, String date) {
        String baseUrl = buildApiUrl(sourceLocation);
        HttpMethod method = HttpMethod.valueOf(sourceLocation.getHttpMethod().toUpperCase());
        HttpHeaders headers = buildHeaders(sourceLocation);
        Object body = buildBody(sourceLocation, date, headers);
        String url = buildUrlWithParamsAndPathVars(baseUrl, sourceLocation, date);

        String authType = Optional.ofNullable(sourceLocation.getAuthType())
                .map(Enum::name)
                .orElse("NONE");
        
        if ("OAUTH_CLIENT".equals(authType) && sourceLocation.getClientId() != null && sourceLocation.getClientSecret() != null) {
            String token = fetchOAuthToken(sourceLocation);
            headers.add("Authorization", "Bearer " + token);
        }

        HttpEntity<Object> entity = new HttpEntity<>(body, headers);
        ResponseEntity<String> response = restTemplate.exchange(url, method, entity, String.class);

        if (response.getStatusCode() != HttpStatus.OK) {
            throw new RuntimeException("API request failed: " + response.getStatusCode());
        }

        String responseBody = response.getBody();
        String format = sourceLocation.getResponseFormat().toUpperCase();
        List<Map<String, Object>> data;
        if ("JSON".equals(format)) {
            data = parseJson(responseBody, sourceLocation.getResponseDataPath());
        } else if ("XML".equals(format)) {
            data = parseXml(responseBody, sourceLocation.getResponseDataPath());
        } else {
            throw new ResourceValidationException("Unsupported response format: " + format);
        }

        Set<String> keys = new LinkedHashSet<>();
        for (Map<String, Object> row : data) {
            addKeysRecursively(row, "", keys);
        }
        List<String> columnNames = new ArrayList<>(keys);

        List<TransactionRecord> records = new ArrayList<>();
        for (Map<String, Object> row : data) {
            List<Object> rowData = new ArrayList<>();
            for (String key : columnNames) {
                rowData.add(getNestedValue(row, key));
            }
            records.add(new TransactionRecord(columnNames, rowData));
        }
        log.info("Retrieved {} records from API", records.size());
        return records;
    }

    private String buildApiUrl(SourceLocation sourceLocation) {
        String protocol = sourceLocation.getProtocol();
        String portStr = (sourceLocation.getPort() != null) ? ":" + sourceLocation.getPort() : "";
        return protocol + "://" + sourceLocation.getHostname() + portStr + sourceLocation.getRemotePath();
    }

    private HttpHeaders buildHeaders(SourceLocation sourceLocation) {
        HttpHeaders headers = new HttpHeaders();
        for (ApiHeader header : sourceLocation.getApiHeaders()) {
            headers.add(header.getHeaderName(), header.getHeaderValue());
        }
        
        String authType = Optional.ofNullable(sourceLocation.getAuthType())
                .map(Enum::name)
                .orElse("NONE");
        
        if ("BASIC".equals(authType) && sourceLocation.getUsername() != null && sourceLocation.getPassword() != null) {
            String auth = sourceLocation.getUsername() + ":" + sourceLocation.getPassword();
            String encodedAuth = Base64.getEncoder().encodeToString(auth.getBytes());
            headers.add("Authorization", "Basic " + encodedAuth);
        } else if ("BEARER".equals(authType) && sourceLocation.getApiKey() != null) {
            headers.add("Authorization", "Bearer " + sourceLocation.getApiKey());
        }
        return headers;
    }

    private String buildUrlWithParamsAndPathVars(String baseUrl, SourceLocation sourceLocation, String date) {
        UriComponentsBuilder builder = UriComponentsBuilder.fromHttpUrl(baseUrl);
        String path = baseUrl;
        MultiValueMap<String, String> params = new LinkedMultiValueMap<>();

        for (ApiAttribute attr : sourceLocation.getApiAttributes()) {
            if (!"REQUEST_BODY".equals(attr.getType())) {
                String value = attr.getAttributeValue().replace("{date}", date);
                if ("PARAMS".equals(attr.getType())) {
                    params.add(attr.getAttributeName(), value);
                } else if ("PATH_VARIABLE".equals(attr.getType())) {
                    path = path.replace("{" + attr.getAttributeName() + "}", value);
                }
            }
        }
        return builder.uri(URI.create(path)).queryParams(params).build().toUriString();
    }

    private Object buildBody(SourceLocation sourceLocation, String date, HttpHeaders headers) {
        String bodyType = Optional.ofNullable(sourceLocation.getBodyType())
                .map(Enum::name)
                .orElse("NONE");
        
        if ("NONE".equals(bodyType)) return null;

        if ("RAW".equals(bodyType)) {
            String rawTemplate = sourceLocation.getQuery();
            if (rawTemplate == null) throw new ResourceValidationException("Query must be set for RAW body");
            return rawTemplate.replace("{date}", date);
        }

        // For key-value based
        Map<String, Object> bodyMap = new HashMap<>();
        MultiValueMap<String, String> formData = new LinkedMultiValueMap<>();
        for (ApiAttribute attr : sourceLocation.getApiAttributes()) {
            if ("REQUEST_BODY".equals(attr.getType())) {
                String name = attr.getAttributeName();
                String value = attr.getAttributeValue().replace("{date}", date);
                if ("FORM_DATA".equals(bodyType)) {
                    formData.add(name, value);
                } else {
                    // Nested with dot notation
                    String[] parts = name.split("\\.");
                    Map<String, Object> current = bodyMap;
                    for (int i = 0; i < parts.length - 1; i++) {
                        current = (Map<String, Object>) current.computeIfAbsent(parts[i], k -> new HashMap<>());
                    }
                    current.put(parts[parts.length - 1], value);
                }
            }
        }

        if ("FORM_DATA".equals(bodyType)) {
            headers.setContentType(MediaType.MULTIPART_FORM_DATA);
            return formData;
        } else if ("XML".equals(bodyType)) {
            headers.setContentType(MediaType.APPLICATION_XML);
            try {
                return xmlMapper.writeValueAsString(bodyMap);
            } catch (Exception e) {
                throw new RuntimeException("Failed to build XML body", e);
            }
        } else {  // JSON
            headers.setContentType(MediaType.APPLICATION_JSON);
            return bodyMap;
        }
    }

    private String fetchOAuthToken(SourceLocation sourceLocation) {
        String tokenUrl = buildApiUrl(sourceLocation).replace(sourceLocation.getRemotePath(), Optional.ofNullable(sourceLocation.getTokenPath()).orElse("/oauth/token"));
        MultiValueMap<String, String> body = new LinkedMultiValueMap<>();
        body.add("grant_type", "client_credentials");
        body.add("client_id", sourceLocation.getClientId());
        body.add("client_secret", sourceLocation.getClientSecret());
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
        HttpEntity<MultiValueMap<String, String>> entity = new HttpEntity<>(body, headers);
        ResponseEntity<Map> response = restTemplate.postForEntity(tokenUrl, entity, Map.class);
        return (String) response.getBody().get("access_token");
    }

    private List<Map<String, Object>> parseJson(String body, String dataPath) {
        try {
            JsonNode node = objectMapper.readTree(body);
            if (dataPath != null && !dataPath.isEmpty()) {
                String[] paths = dataPath.split("\\.");
                for (String path : paths) {
                    node = node.path(path);
                    if (node.isMissingNode()) {
                        throw new RuntimeException("Data path not found in JSON: " + dataPath);
                    }
                }
            }
            if (node.isArray()) {
                return objectMapper.convertValue(node, List.class);
            } else {
                throw new RuntimeException("Unexpected JSON structure; expected array at path: " + dataPath);
            }
        } catch (IOException e) {
            throw new RuntimeException("Failed to parse JSON", e);
        }
    }

    private List<Map<String, Object>> parseXml(String body, String dataPath) {
        try {
            JsonNode node = xmlMapper.readTree(body);
            if (dataPath != null && !dataPath.isEmpty()) {
                String[] paths = dataPath.split("\\.");
                for (String path : paths) {
                    node = node.path(path);
                    if (node.isMissingNode()) {
                        throw new RuntimeException("Data path not found in XML: " + dataPath);
                    }
                }
            }
            if (node.isArray()) {
                return xmlMapper.convertValue(node, List.class);
            } else {
                throw new RuntimeException("Unexpected XML structure; expected array at path: " + dataPath);
            }
        } catch (IOException e) {
            throw new RuntimeException("Failed to parse XML", e);
        }
    }

    private void addKeysRecursively(Map<String, Object> map, String prefix, Set<String> keys) {
        map.forEach((k, v) -> {
            String key = prefix.isEmpty() ? k : prefix + "." + k;
            keys.add(key);
            if (v instanceof Map) {
                addKeysRecursively((Map<String, Object>) v, key, keys);
            }
        });
    }

    private Object getNestedValue(Map<String, Object> map, String key) {
        if (!key.contains(".")) {
            return map.get(key);
        }
        String[] parts = key.split("\\.");
        Object current = map;
        for (String part : parts) {
            if (current instanceof Map) {
                current = ((Map<String, Object>) current).get(part);
            } else {
                return null;
            }
        }
        return current;
    }

    private String generateFilename(FileConfig fileConfig, String date) {
        String baseName = fileConfig.getFileName();
        String dateFormat = fileConfig.getFileDateFormat();
        // Assuming getFileExtension() returns either an enum or a String
        String extension;
        try {
            // Try to get it as an enum
            extension = fileConfig.getFileExtension().toString().toLowerCase();
        } catch (Exception e) {
            // If it's already a String
            extension = fileConfig.getFileExtension();
        }
        
        StringBuilder filename = new StringBuilder(baseName);
        if (dateFormat != null && !dateFormat.isEmpty()) {
            DateTimeFormatter formatter = DateTimeFormatter.ofPattern(dateFormat);
            LocalDate localDate = LocalDate.parse(date);
            LocalDateTime parsedDate = localDate.atStartOfDay();
            String dateStr = parsedDate.format(formatter);
            filename.append("_").append(dateStr);
        }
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