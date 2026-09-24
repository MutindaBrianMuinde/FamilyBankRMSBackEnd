package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.utils;

import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.FileInputStream;
import java.io.FilenameFilter;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Slf4j
@Service
public class FileRenameService {

    private static final Pattern SESSION_DATE_PATTERN = Pattern.compile("(\\d{1,2})/(\\d{1,2})/(\\d{4})");
    private static final Pattern SESSION_NUMBER_PATTERN = Pattern.compile("(\\d+)");

    public void renameReportFiles(File directory) {
        if (directory == null || !directory.exists() || !directory.isDirectory()) {
            log.warn("[FileRename] Invalid directory provided: {}", directory);
            return;
        }

        // List all files matching Report*.xls (case-insensitive)
        File[] reportFiles = directory.listFiles(new FilenameFilter() {
            @Override
            public boolean accept(File dir, String name) {
                String nameLower = name.toLowerCase();
                return nameLower.startsWith("report") && 
                       (nameLower.endsWith(".xls") || nameLower.endsWith(".xlsx"));
            }
        });

        if (reportFiles == null || reportFiles.length == 0) {
            log.info("[FileRename] No Report*.xls files found in directory");
            return;
        }

        // Track used names to handle duplicates
        Map<String, Integer> nameTracker = new HashMap<>();
        int renamedCount = 0;
        int skippedCount = 0;

        for (File file : reportFiles) {
            try {
                boolean renamed = processAndRenameFile(file, nameTracker);
                if (renamed) {
                    renamedCount++;
                } else {
                    skippedCount++;
                }
            } catch (Exception e) {
                log.error("[FileRename] Error processing file '{}': {}", file.getName(), e.getMessage());
                skippedCount++;
            }
        }

        log.info("[FileRename] Completed: {} renamed, {} skipped", renamedCount, skippedCount);
    }

    private boolean processAndRenameFile(File file, Map<String, Integer> nameTracker) {
        String reportName = null;
        String sessionDateRaw = null;
        String sessionNoRaw = null;

        try (FileInputStream fis = new FileInputStream(file);
             Workbook workbook = WorkbookFactory.create(fis)) {

            Sheet sheet = workbook.getSheetAt(0);
            if (sheet == null) {
                log.warn("[FileRename] SKIP (no sheet): {}", file.getName());
                return false;
            }

            reportName = getCellValueAsString(sheet, 2, 1);
            sessionDateRaw = getCellValueAsString(sheet, 8, 1);
            sessionNoRaw = getCellValueAsString(sheet, 8, 2);

        } catch (IOException e) {
            log.error("[FileRename] ERROR reading file '{}': {}", file.getName(), e.getMessage());
            return false;
        }

        // Validate report name
        if (reportName == null || reportName.isBlank()) {
            log.warn("[FileRename] SKIP (no report name): {}", file.getName());
            return false;
        }

        // Extract and validate session date
        String sessionDate = extractSessionDate(sessionDateRaw);
        if (sessionDate == null) {
            log.warn("[FileRename] SKIP (missing/invalid session date '{}' ): {}", sessionDateRaw, file.getName());
            return false;
        }

        // Extract and validate session number
        String sessionNo = extractSessionNumber(sessionNoRaw);
        if (sessionNo == null) {
            log.warn("[FileRename] SKIP (missing/invalid session number '{}'): {}", sessionNoRaw, file.getName());
            return false;
        }

        // Clean report name: replace whitespace with _, strip non-word chars
        String reportNameClean = cleanReportName(reportName);
        String extension = file.getName().toLowerCase().endsWith(".xlsx") ? ".xlsx" : ".xls";

        // Build new filename
        String newName = String.format("%s_Session%s_%s%s", reportNameClean, sessionNo, sessionDate, extension);

        // Handle duplicates
        if (nameTracker.containsKey(newName)) {
            int counter = nameTracker.get(newName) + 1;
            nameTracker.put(newName, counter);
            
            String baseName = newName.substring(0, newName.lastIndexOf('.'));
            newName = String.format("%s_(%d)%s", baseName, counter, extension);
        } else {
            nameTracker.put(newName, 1);
        }

        // Check if file already has the correct name
        if (file.getName().equals(newName)) {
            log.debug("[FileRename] File already correctly named: {}", file.getName());
            return false;
        }

        // Perform the rename
        return renameFile(file, newName);
    }

    private String getCellValueAsString(Sheet sheet, int rowIndex, int colIndex) {
        Row row = sheet.getRow(rowIndex);
        if (row == null) {
            return null;
        }

        Cell cell = row.getCell(colIndex);
        if (cell == null) {
            return null;
        }

        try {
            switch (cell.getCellType()) {
                case STRING:
                    return cell.getStringCellValue().trim();
                case NUMERIC:
                    if (DateUtil.isCellDateFormatted(cell)) {
                        java.util.Date date = cell.getDateCellValue();
                        java.text.SimpleDateFormat sdf = new java.text.SimpleDateFormat("M/d/yyyy");
                        return sdf.format(date);
                    } else {
                        // Return numeric value without decimal if it's a whole number
                        double numValue = cell.getNumericCellValue();
                        if (numValue == Math.floor(numValue)) {
                            return String.valueOf((long) numValue);
                        }
                        return String.valueOf(numValue);
                    }
                case BOOLEAN:
                    return String.valueOf(cell.getBooleanCellValue());
                case FORMULA:
                    try {
                        return cell.getStringCellValue().trim();
                    } catch (Exception e) {
                        try {
                            return String.valueOf(cell.getNumericCellValue());
                        } catch (Exception e2) {
                            return null;
                        }
                    }
                case BLANK:
                default:
                    return null;
            }
        } catch (Exception e) {
            log.debug("[FileRename] Error reading cell [{},{}]: {}", rowIndex, colIndex, e.getMessage());
            return null;
        }
    }

    private String extractSessionDate(String rawValue) {
        if (rawValue == null || rawValue.isBlank()) {
            return null;
        }

        Matcher matcher = SESSION_DATE_PATTERN.matcher(rawValue);
        if (matcher.find()) {
            try {
                int month = Integer.parseInt(matcher.group(1));
                int day = Integer.parseInt(matcher.group(2));
                int year = Integer.parseInt(matcher.group(3));

                // Format as yyyyMMdd
                return String.format("%04d%02d%02d", year, month, day);
            } catch (NumberFormatException e) {
                log.debug("[FileRename] Failed to parse session date: {}", rawValue);
                return null;
            }
        }

        return null;
    }

    private String extractSessionNumber(String rawValue) {
        if (rawValue == null || rawValue.isBlank()) {
            return null;
        }

        Matcher matcher = SESSION_NUMBER_PATTERN.matcher(rawValue);
        if (matcher.find()) {
            return matcher.group(1);
        }

        return null;
    }

    private String cleanReportName(String reportName) {
        if (reportName == null) {
            return "";
        }
        
        // Replace whitespace with underscore
        String cleaned = reportName.replaceAll("\\s+", "_");
        
        // Remove non-word characters (keep letters, digits, underscore, hyphen)
        cleaned = cleaned.replaceAll("[^\\w_-]", "");
        
        return cleaned;
    }

    private boolean renameFile(File source, String newName) {
        Path sourcePath = source.toPath();
        Path targetPath = sourcePath.resolveSibling(newName);

        try {
            // Try atomic move first
            Files.move(sourcePath, targetPath, StandardCopyOption.ATOMIC_MOVE);
            log.info("[FileRename] RENAMED: {} -> {}", source.getName(), newName);
            return true;
        } catch (AtomicMoveNotSupportedException e) {
            try {
                Files.move(sourcePath, targetPath, StandardCopyOption.REPLACE_EXISTING);
                log.info("[FileRename] RENAMED: {} -> {}", source.getName(), newName);
                return true;
            } catch (IOException ex) {
                log.error("[FileRename] RENAME FAILED: {} - {}", source.getName(), ex.getMessage());
                return false;
            }
        } catch (IOException e) {
            log.error("[FileRename] RENAME FAILED: {} - {}", source.getName(), e.getMessage());
            return false;
        }
    }
}
