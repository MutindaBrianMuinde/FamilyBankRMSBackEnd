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
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Slf4j
@Service
public class FileRenameService {

    private static final Pattern SESSION_DATE_PATTERN = Pattern.compile("(\\d{1,2})/(\\d{1,2})/(\\d{4})");
    private static final Pattern SESSION_NUMBER_PATTERN = Pattern.compile("(\\d+)");

    // --- Header scan configuration -------------------------------------------------
    // The metadata block always sits near the top-left of the sheet. We scan a
    // bounded window rather than fixed cells so layout shifts (B9/C9 vs B8/C8,
    // extra/missing header rows) are handled automatically.
    private static final int MAX_SCAN_ROWS = 25;
    private static final int MAX_SCAN_COLS = 8;

    // Label keywords are matched case-insensitively against whitespace-normalized
    // cell text. Add new synonyms here to adapt to future file variants - no other
    // code change required.
    private static final String[] REPORT_NAME_LABELS = { "presentment transaction" };
    private static final String[] SESSION_DATE_LABELS = { "session date" };
    private static final String[] SESSION_NUMBER_LABELS = { "session no", "session number" };


    /**
     * Scans the directory for Report*.xls files and renames them based on metadata.
     * Files remain in the same directory after rename.
     * 
     * @param directory The directory to scan for files
     */
    public void renameReportFiles(File directory) {
        renameAndMoveReportFiles(directory, null, false);
    }

    public void renameAndMoveReportFiles(File stagingDirectory, String destinationBasePath, boolean moveEnabled) {
        if (stagingDirectory == null || !stagingDirectory.exists() || !stagingDirectory.isDirectory()) {
            log.warn("[FileRename] Invalid staging directory provided: {}", stagingDirectory);
            return;
        }

        log.info("[FileRename] Scanning staging directory for Report*.xls files: {}", stagingDirectory.getAbsolutePath());
        if (moveEnabled) {
            log.info("[FileRename] Post-rename move ENABLED. Destination base: {}", destinationBasePath);
        }

        // List all files matching Report*.xls (case-insensitive)
        File[] reportFiles = stagingDirectory.listFiles(new FilenameFilter() {
            @Override
            public boolean accept(File dir, String name) {
                String nameLower = name.toLowerCase();
                return nameLower.startsWith("report") && 
                       (nameLower.endsWith(".xls") || nameLower.endsWith(".xlsx"));
            }
        });

        if (reportFiles == null || reportFiles.length == 0) {
            log.info("[FileRename] No Report*.xls files found in staging directory");
            return;
        }

        log.info("[FileRename] Found {} Report*.xls file(s) to process", reportFiles.length);

        // Track used names to handle duplicates
        Map<String, Integer> nameTracker = new HashMap<>();
        int renamedCount = 0;
        int movedCount = 0;
        int skippedCount = 0;

        for (File file : reportFiles) {
            try {
                RenameResult result = processAndRenameFile(file, nameTracker, destinationBasePath, moveEnabled);
                if (result.renamed) {
                    renamedCount++;
                }
                if (result.moved) {
                    movedCount++;
                }
                if (!result.renamed && !result.moved) {
                    skippedCount++;
                }
            } catch (Exception e) {
                log.error("[FileRename] Error processing file '{}': {}", file.getName(), e.getMessage());
                skippedCount++;
            }
        }

        log.info("[FileRename] Completed: {} renamed, {} moved, {} skipped", renamedCount, movedCount, skippedCount);
    }

    /**
     * Result object for rename/move operations
     */
    private static class RenameResult {
        boolean renamed;
        boolean moved;
        String newFileName;

        RenameResult(boolean renamed, boolean moved, String newFileName) {
            this.renamed = renamed;
            this.moved = moved;
            this.newFileName = newFileName;
        }
    }

    /**
     * Processes a single file: reads metadata, renames it, and optionally moves to destination.
     */
    private RenameResult processAndRenameFile(File file, Map<String, Integer> nameTracker, 
                                               String destinationBasePath, boolean moveEnabled) {
        String reportName = null;
        String sessionDateRaw = null;
        String sessionNoRaw = null;

        // Read metadata from the XLS file
        try (FileInputStream fis = new FileInputStream(file);
             Workbook workbook = WorkbookFactory.create(fis)) {

            Sheet sheet = workbook.getSheetAt(0);
            if (sheet == null) {
                log.warn("[FileRename] SKIP (no sheet): {}", file.getName());
                return new RenameResult(false, false, null);
            }

            // Label-based scan of the header block. Instead of relying on fixed
            // cell coordinates (which break when third-party files shift rows,
            // e.g. B9/C9 vs B8/C8), we scan the top rows for cells whose text
            // contains known labels and pull the value from the same cell.
            HeaderMetadata meta = scanHeaderMetadata(sheet);
            reportName = meta.reportName;
            sessionDateRaw = meta.sessionDateRaw;
            sessionNoRaw = meta.sessionNoRaw;
            
            // Debug: log what we found
            log.info("[FileRename] File '{}': reportName='{}', sessionDate='{}', sessionNo='{}'", 
                    file.getName(), reportName, sessionDateRaw, sessionNoRaw);

        } catch (IOException e) {
            log.error("[FileRename] ERROR reading file '{}': {}", file.getName(), e.getMessage());
            return new RenameResult(false, false, null);
        }

        // Validate report name
        if (reportName == null || reportName.isBlank()) {
            log.warn("[FileRename] SKIP (no report name): {}", file.getName());
            return new RenameResult(false, false, null);
        }

        // Extract and validate session date
        String sessionDate = extractSessionDate(sessionDateRaw);
        if (sessionDate == null) {
            log.warn("[FileRename] SKIP (missing/invalid session date '{}' ): {}", sessionDateRaw, file.getName());
            return new RenameResult(false, false, null);
        }

        // Extract and validate session number
        String sessionNo = extractSessionNumber(sessionNoRaw);
        if (sessionNo == null) {
            log.warn("[FileRename] SKIP (missing/invalid session number '{}'): {}", sessionNoRaw, file.getName());
            return new RenameResult(false, false, null);
        }

        // Clean report name: replace whitespace with _, strip non-word chars
        String reportNameClean = cleanReportName(reportName);

        // Determine file extension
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

        boolean renamed = false;
        boolean moved = false;

        // Check if file already has the correct name
        if (!file.getName().equals(newName)) {
            // Perform the rename (in place)
            renamed = renameFile(file, newName);
            if (renamed) {
                // Update file reference to the renamed file
                file = new File(file.getParent(), newName);
            }
        } else {
            log.debug("[FileRename] File already correctly named: {}", file.getName());
        }

        // If move is enabled, move the file to the appropriate destination folder
        if (moveEnabled && destinationBasePath != null && !destinationBasePath.isBlank()) {
            log.info("[FileRename] Move enabled - attempting move for: {} to base: {}", file.getName(), destinationBasePath);
            moved = moveFileToDestination(file, newName, destinationBasePath);
        } else {
            log.debug("[FileRename] Move not enabled or no destination path. moveEnabled={}, destinationBasePath={}", 
                    moveEnabled, destinationBasePath);
        }

        return new RenameResult(renamed, moved, newName);
    }

    /**
     * Determines the destination subfolder based on filename content and moves the file.
     * 
     * Rules:
     * - Contains "FCY" → /FCY/FCY_Thirdparty/
     * - Contains "Outward" → /OUTWARDS/
     * - Contains "Inward" → /INWARDS/
     * 
     * @param file The file to move (already renamed)
     * @param fileName The new filename
     * @param destinationBasePath The base destination path
     * @return true if move succeeded, false otherwise
     */
    private boolean moveFileToDestination(File file, String fileName, String destinationBasePath) {
        log.info("[FileRename] Attempting to move file: {} to destination base: {}", fileName, destinationBasePath);
        
        String subFolder = determineDestinationSubfolder(fileName);
        
        if (subFolder == null) {
            log.warn("[FileRename] MOVE SKIP - No matching rule (FCY/Outward/Inward) found for file: {}", fileName);
            return false;
        }

        log.info("[FileRename] Determined subfolder: {} for file: {}", subFolder, fileName);

        // Normalize the destination base path
        String normalizedBasePath = destinationBasePath;
        if (normalizedBasePath.endsWith(File.separator)) {
            normalizedBasePath = normalizedBasePath.substring(0, normalizedBasePath.length() - 1);
        }
        
        // Check if the destination path already ends with the target subfolder (avoid duplication)
        // Handle both simple (INWARDS) and nested (FCY/FCY_Thirdparty) subfolders
        String basePathUpper = normalizedBasePath.toUpperCase();
        String subFolderUpper = subFolder.toUpperCase();
        
        String fullDestinationPath;
        if (basePathUpper.endsWith(subFolderUpper) || 
            basePathUpper.endsWith(subFolderUpper.replace(File.separator, "/")) ||
            basePathUpper.contains(File.separator + subFolderUpper) ||
            basePathUpper.contains("/" + subFolderUpper)) {
            // Path already contains the subfolder, don't append again
            log.info("[FileRename] Destination path '{}' already contains subfolder '{}', not appending", 
                    destinationBasePath, subFolder);
            fullDestinationPath = destinationBasePath;
        } else {
            // Append subfolder to base path
            fullDestinationPath = normalizedBasePath + File.separator + subFolder;
        }

        // Ensure destination directory exists
        File destDir = new File(fullDestinationPath);
        if (!destDir.exists()) {
            boolean created = destDir.mkdirs();
            if (!created) {
                log.error("[FileRename] MOVE FAILED - Cannot create destination directory: {}", fullDestinationPath);
                return false;
            }
            log.info("[FileRename] Created destination directory: {}", fullDestinationPath);
        }

        // Move the file
        Path sourcePath = file.toPath();
        Path targetPath = destDir.toPath().resolve(fileName);

        try {
            Files.move(sourcePath, targetPath, StandardCopyOption.REPLACE_EXISTING);
            log.info("[FileRename] MOVED: {} -> {}", file.getName(), targetPath);
            return true;
        } catch (IOException e) {
            log.error("[FileRename] MOVE FAILED: {} to {} - {}", file.getName(), targetPath, e.getMessage());
            return false;
        }
    }

    /**
     * Determines the destination subfolder based on filename content.
     * 
     * Rules (case-insensitive):
     * - Contains "FCY" → FCY/FCY_Thirdparty
     * - Contains "Outward" → OUTWARDS
     * - Contains "Inward" → INWARDS
     * 
     * @param fileName The filename to analyze
     * @return The subfolder path, or null if cannot be determined
     */
    private String determineDestinationSubfolder(String fileName) {
        if (fileName == null) {
            return null;
        }

        String fileNameUpper = fileName.toUpperCase();

        // Check for FCY (Foreign Cheques)
        if (fileNameUpper.contains("FCY")) {
            return "FCY" + File.separator + "FCY_Thirdparty";
        }

        // Check for Outward (Local EFTs and Local Cheques - Outward)
        if (fileNameUpper.contains("OUTWARD")) {
            return "OUTWARDS";
        }

        // Check for Inward (Local EFTs and Local Cheques - Inward)
        if (fileNameUpper.contains("INWARD")) {
            return "INWARDS";
        }

        // If none of the rules match, log and return null
        log.debug("[FileRename] No destination rule matched for filename: {}", fileName);
        return null;
    }

    /**
     * Holds the raw metadata values extracted from the header block.
     */
    private static class HeaderMetadata {
        String reportName;
        String sessionDateRaw;
        String sessionNoRaw;
    }

    /**
     * Scans the top-left header window row-by-row and extracts report name,
     * session date and session number by matching label keywords inside each
     * cell's text (labels and values share the same cell, e.g.
     * "Session Date:  09/29/2026").
     *
     * <p>Efficiency: a single pass over at most {@link #MAX_SCAN_ROWS} x
     * {@link #MAX_SCAN_COLS} cells, short-circuiting as soon as all three values
     * are found. This is O(rows x cols) bounded to a tiny constant window, so it
     * stays fast regardless of total sheet size (data rows below the header are
     * never visited).
     *
     * <p>Adaptability: label synonyms live in the *_LABELS arrays. New file
     * variants are handled by adding a keyword there, with no logic change.
     */
    private HeaderMetadata scanHeaderMetadata(Sheet sheet) {
        HeaderMetadata meta = new HeaderMetadata();

        int lastRow = Math.min(sheet.getLastRowNum(), MAX_SCAN_ROWS - 1);

        for (int r = 0; r <= lastRow; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }

            int lastCol = Math.min(row.getLastCellNum(), MAX_SCAN_COLS);
            for (int c = 0; c < lastCol; c++) {
                String cellText = getCellValueAsString(sheet, r, c);
                if (cellText == null || cellText.isBlank()) {
                    continue;
                }

                String normalized = cellText.replaceAll("\\s+", " ").trim().toLowerCase();

                if (meta.reportName == null && containsAny(normalized, REPORT_NAME_LABELS)) {
                    // Report name is the full cell text (label IS the name here).
                    meta.reportName = cellText.trim();
                } else if (meta.sessionDateRaw == null && containsAny(normalized, SESSION_DATE_LABELS)) {
                    meta.sessionDateRaw = cellText.trim();
                } else if (meta.sessionNoRaw == null && containsAny(normalized, SESSION_NUMBER_LABELS)) {
                    meta.sessionNoRaw = cellText.trim();
                }

                // Short-circuit: stop as soon as everything is found.
                if (meta.reportName != null && meta.sessionDateRaw != null && meta.sessionNoRaw != null) {
                    return meta;
                }
            }
        }

        return meta;
    }

    /**
     * Returns true if {@code haystack} contains any of the given keywords.
     */
    private boolean containsAny(String haystack, String[] keywords) {
        for (String kw : keywords) {
            if (haystack.contains(kw)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Gets cell value as string, handling different cell types.
     */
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
                        // Format date as M/d/yyyy to match expected pattern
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

    /**
     * Extracts session date from raw value and formats as yyyyMMdd.
     * Expected input format: M/d/yyyy or MM/dd/yyyy
     */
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

                return String.format("%04d%02d%02d", year, month, day);
            } catch (NumberFormatException e) {
                log.debug("[FileRename] Failed to parse session date: {}", rawValue);
                return null;
            }
        }

        return null;
    }

    /**
     * Extracts numeric session number from raw value.
     */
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

    /**
     * Cleans report name by replacing whitespace with underscore and removing non-word characters.
     */
    private String cleanReportName(String reportName) {
        if (reportName == null) {
            return "";
        }
        
        String cleaned = reportName.replaceAll("\\s+", "_");
        cleaned = cleaned.replaceAll("[^\\w_-]", "");
        
        return cleaned;
    }

    /**
     * Performs the actual file rename using Files.move.
     */
    private boolean renameFile(File source, String newName) {
        Path sourcePath = source.toPath();
        Path targetPath = sourcePath.resolveSibling(newName);

        try {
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
