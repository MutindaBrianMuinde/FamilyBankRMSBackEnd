package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.utils;

import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.DTOs.FileDestinationDTO;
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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Slf4j
@Service
public class FileRenameService {

    private static final Pattern SESSION_DATE_PATTERN = Pattern.compile("(\\d{1,2})/(\\d{1,2})/(\\d{4})");
    private static final Pattern SESSION_NUMBER_PATTERN = Pattern.compile("(\\d+)");

    // Matches the trailing date + extension produced by the renamer, e.g.
    // "Inward_Session54_20260929.xls" -> strips "_20260929.xls" leaving
    // "Inward_Session54". The date token is the 8-digit yyyyMMdd emitted by
    // extractSessionDate(); the extension is .xls or .xlsx (case-insensitive).
    private static final Pattern DATE_SUFFIX_PATTERN =
            Pattern.compile("_(\\d{8})\\.(xlsx|xls)$", Pattern.CASE_INSENSITIVE);

    // Name of the quarantine subfolder (created under the staging path) that
    // receives files which could not be matched to a destination config or
    // failed to rename.
    private static final String UNKNOWN_SUBFOLDER = "unknown";

    // --- Header scan configuration -------------------------------------------------
    // The metadata block always sits near the top-left of the sheet. We scan a
    // bounded window rather than fixed cells so layout shifts (B9/C9 vs B8/C8,
    // extra/missing header rows) are handled automatically.
    private static final int MAX_SCAN_ROWS = 25;
    private static final int MAX_SCAN_COLS = 8;

    // Label keywords are matched case-insensitively against whitespace-normalized
    // cell text. Add new synonyms here to adapt to future file variants - no other
    // code change required.
    private static final String[] REPORT_NAME_LABELS = { "inward", "outward" };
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
     * Renames every {@code Report*.xls} file in the staging directory and then
     * moves each renamed file to the {@code localPath} of the {@code FileConfig}
     * that owns it — routing per file config rather than dumping every file into
     * a single destination.
     *
     * <p>Matching: each renamed file's trailing {@code _<yyyyMMdd><ext>} suffix is
     * stripped to form a key, which is compared for <b>exact</b> equality against
     * {@link FileDestinationDTO#getFileName()} (a single trailing underscore is
     * normalized on both sides). Files sharing a destination are moved as a group.
     *
     * <p>On a name clash at the destination the existing file is <b>replaced</b>.
     *
     * <p>Any file that matches no destination, or that failed to rename, is moved
     * to {@code {stagingPath}/unknown/} with its current on-disk name.
     *
     * <p>This method performs <b>no</b> database access. Instead it derives the
     * exact match key for each renamed file and hands the distinct key set to the
     * supplied {@code destinationResolver}, which performs a single targeted
     * lookup (e.g. {@code WHERE fileName IN (:keys)}) — never a blind scan of all
     * destination configs.
     *
     * @param stagingDirectory    the shared staging directory to scan
     * @param destinationResolver given the distinct set of candidate file-name keys
     *                            (both bare and trailing-underscore forms), returns
     *                            the matching (fileName, localPath) mappings
     */
    public void renameAndBatchMoveReportFiles(File stagingDirectory,
                                              Function<Set<String>, List<FileDestinationDTO>> destinationResolver) {
        if (stagingDirectory == null || !stagingDirectory.exists() || !stagingDirectory.isDirectory()) {
            log.warn("[FileRename][BatchMove] ABORT - invalid staging directory: {}", stagingDirectory);
            return;
        }

        long runStart = System.currentTimeMillis();
        String runId = Long.toHexString(runStart);
        log.info("[FileRename][BatchMove][{}] ===== START =====", runId);
        log.info("[FileRename][BatchMove][{}] Staging dir: {}", runId, stagingDirectory.getAbsolutePath());

        File[] reportFiles = stagingDirectory.listFiles((dir, name) -> {
            String nameLower = name.toLowerCase();
            return nameLower.startsWith("report")
                    && (nameLower.endsWith(".xls") || nameLower.endsWith(".xlsx"));
        });

        if (reportFiles == null || reportFiles.length == 0) {
            log.info("[FileRename][BatchMove][{}] DISCOVERY - no Report*.xls files found in staging; nothing to do", runId);
            log.info("[FileRename][BatchMove][{}] ===== END (no-op) in {} ms =====",
                    runId, System.currentTimeMillis() - runStart);
            return;
        }

        log.info("[FileRename][BatchMove][{}] DISCOVERY - found {} Report*.xls file(s) in staging:",
                runId, reportFiles.length);
        for (File f : reportFiles) {
            log.info("[FileRename][BatchMove][{}]   staged file: '{}'", runId, f.getName());
        }

        // Phase 1: rename in place within staging. Collect the renamed files, and
        // separately collect files that failed to rename (routed to unknown).
        log.info("[FileRename][BatchMove][{}] PHASE 1 - renaming staged files in place", runId);
        Map<String, Integer> nameTracker = new HashMap<>();
        List<File> renamedFiles = new ArrayList<>();
        List<File> failedFiles = new ArrayList<>();

        for (File file : reportFiles) {
            try {
                String originalName = file.getName();
                File renamed = renameInStaging(file, nameTracker);
                if (renamed != null) {
                    renamedFiles.add(renamed);
                    if (renamed.getName().equals(originalName)) {
                        log.info("[FileRename][BatchMove][{}]   RENAME ok (already named): '{}'", runId, originalName);
                    } else {
                        log.info("[FileRename][BatchMove][{}]   RENAME ok: '{}' -> '{}'",
                                runId, originalName, renamed.getName());
                    }
                } else {
                    failedFiles.add(file);
                    log.warn("[FileRename][BatchMove][{}]   RENAME FAILED (will route to unknown): '{}'",
                            runId, originalName);
                }
            } catch (Exception e) {
                log.error("[FileRename][BatchMove][{}]   RENAME ERROR (will route to unknown): '{}' - {}",
                        runId, file.getName(), e.getMessage());
                failedFiles.add(file);
            }
        }
        log.info("[FileRename][BatchMove][{}] PHASE 1 done - {} renamed, {} failed",
                runId, renamedFiles.size(), failedFiles.size());

        // Phase 1.5: derive the distinct candidate key set from the renamed files and
        // resolve destinations with a SINGLE targeted lookup (only these keys).
        Set<String> candidateKeys = new LinkedHashSet<>();
        for (File renamed : renamedFiles) {
            String bare = normalizeKey(stripDateAndExtension(renamed.getName()));
            if (bare == null || bare.isBlank()) {
                continue;
            }
            candidateKeys.add(bare);          // e.g. "Inward_..._Session01"
            candidateKeys.add(bare + "_");    // stored form may carry a trailing underscore
        }
        log.info("[FileRename][BatchMove][{}] LOOKUP - resolving destinations for {} distinct candidate key(s)",
                runId, candidateKeys.size());
        for (String k : candidateKeys) {
            log.info("[FileRename][BatchMove][{}]   candidate key: '{}'", runId, k);
        }
        List<FileDestinationDTO> destinations = candidateKeys.isEmpty()
                ? List.of()
                : destinationResolver.apply(candidateKeys);
        int destCount = destinations == null ? 0 : destinations.size();
        log.info("[FileRename][BatchMove][{}] LOOKUP done - {} destination mapping(s) returned", runId, destCount);
        if (destinations != null) {
            for (FileDestinationDTO d : destinations) {
                log.info("[FileRename][BatchMove][{}]   config mapping: fileName='{}' -> localPath='{}'",
                        runId, d == null ? null : d.getFileName(), d == null ? null : d.getLocalPath());
            }
        }

        // Phase 2: build an exact-match lookup from normalized key -> localPath.
        log.info("[FileRename][BatchMove][{}] PHASE 2 - building destination index (normalized key -> localPath)", runId);
        Map<String, String> keyToLocalPath = buildDestinationIndex(destinations);
        log.info("[FileRename][BatchMove][{}] PHASE 2 done - {} usable destination key(s):",
                runId, keyToLocalPath.size());
        for (Map.Entry<String, String> e : keyToLocalPath.entrySet()) {
            log.info("[FileRename][BatchMove][{}]   index key '{}' -> '{}'", runId, e.getKey(), e.getValue());
        }

        // Phase 3: group renamed files by resolved destination. Renamed-but-unmatched
        // files are left in staging (NOT quarantined); only failed-rename files go to unknown.
        log.info("[FileRename][BatchMove][{}] PHASE 3 - matching renamed files to destinations (exact match on date-stripped key)", runId);
        Map<String, List<File>> groups = new HashMap<>();
        List<File> leftInStaging = new ArrayList<>();

        for (File renamed : renamedFiles) {
            String matchKey = normalizeKey(stripDateAndExtension(renamed.getName()));
            String localPath = resolveDestination(renamed.getName(), keyToLocalPath);
            if (localPath == null || localPath.isBlank()) {
                log.warn("[FileRename][BatchMove][{}]   NO MATCH: '{}' (key='{}') -> LEFT IN STAGING (renamed ok, no destination config)",
                        runId, renamed.getName(), matchKey);
                leftInStaging.add(renamed);
            } else {
                log.info("[FileRename][BatchMove][{}]   MATCH: '{}' (key='{}') -> '{}'",
                        runId, renamed.getName(), matchKey, localPath);
                groups.computeIfAbsent(localPath, k -> new ArrayList<>()).add(renamed);
            }
        }
        log.info("[FileRename][BatchMove][{}] PHASE 3 done - {} destination group(s), {} left in staging (renamed, unmatched)",
                runId, groups.size(), leftInStaging.size());
        for (Map.Entry<String, List<File>> g : groups.entrySet()) {
            log.info("[FileRename][BatchMove][{}]   group '{}' <- {} file(s)", runId, g.getKey(), g.getValue().size());
        }

        // Phase 4: move each group to its destination (replace on clash).
        log.info("[FileRename][BatchMove][{}] PHASE 4 - moving grouped files to destinations (replace on clash)", runId);
        int movedCount = 0;
        for (Map.Entry<String, List<File>> entry : groups.entrySet()) {
            String localPath = entry.getKey();
            File destDir = new File(localPath);
            if (!ensureDirectory(destDir)) {
                log.error("[FileRename][BatchMove][{}]   DEST UNAVAILABLE '{}' - leaving {} file(s) in staging",
                        runId, localPath, entry.getValue().size());
                leftInStaging.addAll(entry.getValue());
                continue;
            }
            log.info("[FileRename][BatchMove][{}]   -> destination '{}' ({} file(s))",
                    runId, localPath, entry.getValue().size());
            for (File f : entry.getValue()) {
                File target = new File(destDir, f.getName());
                boolean willReplace = target.exists();
                if (moveInto(f, destDir, f.getName())) {
                    movedCount++;
                    log.info("[FileRename][BatchMove][{}]      MOVED{} '{}' -> '{}'",
                            runId, willReplace ? " (replaced existing)" : "", f.getName(), target.getAbsolutePath());
                } else {
                    leftInStaging.add(f);
                    log.warn("[FileRename][BatchMove][{}]      MOVE FAILED '{}' -> '{}' (left in staging)",
                            runId, f.getName(), target.getAbsolutePath());
                }
            }
        }
        log.info("[FileRename][BatchMove][{}] PHASE 4 done - {} file(s) moved to destinations, {} left in staging",
                runId, movedCount, leftInStaging.size());

        // Phase 5: route ONLY failed-rename files to {stagingPath}/unknown.
        // Renamed-but-unmatched files (and files whose destination move failed) are
        // intentionally left in the staging directory, not quarantined.
        log.info("[FileRename][BatchMove][{}] PHASE 5 - routing {} failed-rename file(s) to unknown folder",
                runId, failedFiles.size());
        int unknownCount = routeToUnknown(stagingDirectory, failedFiles, runId);
        log.info("[FileRename][BatchMove][{}] PHASE 5 done - {} file(s) routed to unknown", runId, unknownCount);

        log.info("[FileRename][BatchMove][{}] ===== END in {} ms | summary: discovered={}, renamed={}, moved={}, leftInStaging={}, unknown(failed-rename)={} =====",
                runId, System.currentTimeMillis() - runStart,
                reportFiles.length, renamedFiles.size(), movedCount, leftInStaging.size(), unknownCount);
    }

    /**
     * Renames a single staging file in place (no move) and returns the renamed
     * {@link File}, or {@code null} if it could not be renamed (missing/invalid
     * metadata or an IO failure). A file already correctly named is returned
     * unchanged.
     */
    private File renameInStaging(File file, Map<String, Integer> nameTracker) {
        String newName = computeNewName(file, nameTracker);
        if (newName == null) {
            return null;
        }
        if (file.getName().equals(newName)) {
            return file;
        }
        boolean renamed = renameFile(file, newName);
        if (!renamed) {
            return null;
        }
        return new File(file.getParent(), newName);
    }

    /**
     * Reads metadata and computes the target filename for a report file, or
     * {@code null} when the file should be skipped (no sheet / missing name /
     * invalid session date or number). Mirrors the naming rules used by
     * {@link #processAndRenameFile}.
     */
    private String computeNewName(File file, Map<String, Integer> nameTracker) {
        String reportName;
        String sessionDateRaw;
        String sessionNoRaw;

        try (FileInputStream fis = new FileInputStream(file);
             Workbook workbook = WorkbookFactory.create(fis)) {

            Sheet sheet = workbook.getSheetAt(0);
            if (sheet == null) {
                log.warn("[FileRename] SKIP (no sheet): {}", file.getName());
                return null;
            }
            HeaderMetadata meta = scanHeaderMetadata(sheet);
            reportName = meta.reportName;
            sessionDateRaw = meta.sessionDateRaw;
            sessionNoRaw = meta.sessionNoRaw;
            log.info("[FileRename] Metadata scan for '{}': reportName='{}', sessionDateRaw='{}', sessionNoRaw='{}'",
                    file.getName(), reportName, sessionDateRaw, sessionNoRaw);
        } catch (IOException e) {
            log.error("[FileRename] ERROR reading file '{}': {}", file.getName(), e.getMessage());
            return null;
        }

        if (reportName == null || reportName.isBlank()) {
            log.warn("[FileRename] SKIP (no report name): {}", file.getName());
            return null;
        }

        String sessionDate = extractSessionDate(sessionDateRaw);
        if (sessionDate == null) {
            log.warn("[FileRename] SKIP (missing/invalid session date '{}'): {}", sessionDateRaw, file.getName());
            return null;
        }

        String sessionNo = extractSessionNumber(sessionNoRaw);
        if (sessionNo == null) {
            log.warn("[FileRename] SKIP (missing/invalid session number '{}'): {}", sessionNoRaw, file.getName());
            return null;
        }

        String reportNameClean = cleanReportName(reportName);
        String extension = file.getName().toLowerCase().endsWith(".xlsx") ? ".xlsx" : ".xls";
        String newName = String.format("%s_Session%s_%s%s", reportNameClean, sessionNo, sessionDate, extension);

        if (nameTracker.containsKey(newName)) {
            int counter = nameTracker.get(newName) + 1;
            nameTracker.put(newName, counter);
            String baseName = newName.substring(0, newName.lastIndexOf('.'));
            newName = String.format("%s_(%d)%s", baseName, counter, extension);
        } else {
            nameTracker.put(newName, 1);
        }
        return newName;
    }

    /**
     * Builds a normalized {@code key -> localPath} index from the destination
     * mappings. The key is the stored {@code fileName} with a single trailing
     * underscore trimmed, enabling exact match against the date-stripped renamed
     * filename.
     *
     * <p>Package-private for unit testing of the matching logic.
     */
    Map<String, String> buildDestinationIndex(List<FileDestinationDTO> destinations) {
        Map<String, String> index = new HashMap<>();
        if (destinations == null) {
            return index;
        }
        for (FileDestinationDTO d : destinations) {
            if (d == null || d.getFileName() == null || d.getLocalPath() == null) {
                continue;
            }
            index.put(normalizeKey(d.getFileName()), d.getLocalPath());
        }
        return index;
    }

    /**
     * Resolves the destination local path for a renamed file by stripping its
     * trailing date+extension and exact-matching the result against the index.
     * Returns {@code null} when no destination matches (caller routes to unknown).
     *
     * <p>Package-private for unit testing.
     */
    String resolveDestination(String renamedFileName, Map<String, String> keyToLocalPath) {
        if (keyToLocalPath == null) {
            return null;
        }
        String key = normalizeKey(stripDateAndExtension(renamedFileName));
        return keyToLocalPath.get(key);
    }

    /**
     * Strips the trailing {@code _<yyyyMMdd><ext>} segment produced by the
     * renamer. If the pattern is absent (e.g. the file failed to rename), the
     * extension alone is removed as a fallback.
     *
     * <p>Package-private for unit testing.
     */
    String stripDateAndExtension(String fileName) {
        if (fileName == null) {
            return "";
        }
        Matcher m = DATE_SUFFIX_PATTERN.matcher(fileName);
        if (m.find()) {
            return fileName.substring(0, m.start());
        }
        int dot = fileName.lastIndexOf('.');
        return dot > 0 ? fileName.substring(0, dot) : fileName;
    }

    /**
     * Normalizes a match key: trims whitespace and a single trailing underscore
     * so that stored {@code "Inward_Session54_"} and derived {@code "Inward_Session54"}
     * compare equal.
     *
     * <p>Package-private for unit testing.
     */
    String normalizeKey(String key) {
        if (key == null) {
            return "";
        }
        String trimmed = key.trim();
        if (trimmed.endsWith("_")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }

    /** Ensures a directory exists, creating it (and parents) if needed. */
    private boolean ensureDirectory(File dir) {
        if (dir.exists()) {
            return dir.isDirectory();
        }
        boolean created = dir.mkdirs();
        if (created) {
            log.info("[FileRename] Created directory: {}", dir.getAbsolutePath());
        }
        return created;
    }

    /** Moves a file into a destination directory, replacing any existing file. */
    private boolean moveInto(File file, File destDir, String fileName) {
        Path targetPath = destDir.toPath().resolve(fileName);
        try {
            Files.move(file.toPath(), targetPath, StandardCopyOption.REPLACE_EXISTING);
            return true;
        } catch (IOException e) {
            log.error("[FileRename] MOVE FAILED (io): {} to {} - {}", file.getName(), targetPath, e.getMessage());
            return false;
        }
    }

    /**
     * Moves files that could not be properly renamed into {@code {stagingPath}/unknown/}.
     * Renamed files that simply had no matching destination config are NOT sent here;
     * they are left in the staging directory by the caller.
     * Returns the number of files successfully routed there.
     */
    private int routeToUnknown(File stagingDirectory, List<File> failed, String runId) {
        List<File> toQuarantine = new ArrayList<>(failed);
        if (toQuarantine.isEmpty()) {
            log.info("[FileRename][BatchMove][{}]   nothing to quarantine (no failed-rename files)", runId);
            return 0;
        }

        File unknownDir = new File(stagingDirectory, UNKNOWN_SUBFOLDER);
        if (!ensureDirectory(unknownDir)) {
            log.error("[FileRename][BatchMove][{}]   CANNOT create unknown folder: {} - {} file(s) left in staging",
                    runId, unknownDir.getAbsolutePath(), toQuarantine.size());
            return 0;
        }
        log.info("[FileRename][BatchMove][{}]   unknown folder: {}", runId, unknownDir.getAbsolutePath());

        int routed = 0;
        for (File f : toQuarantine) {
            // Skip if the file is already inside the unknown folder (defensive).
            if (unknownDir.equals(f.getParentFile())) {
                log.info("[FileRename][BatchMove][{}]      SKIP (already in unknown): '{}'", runId, f.getName());
                continue;
            }
            if (moveInto(f, unknownDir, f.getName())) {
                routed++;
                log.info("[FileRename][BatchMove][{}]      -> unknown: '{}'", runId, f.getName());
            } else {
                log.warn("[FileRename][BatchMove][{}]      FAILED to move to unknown: '{}'", runId, f.getName());
            }
        }
        return routed;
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
     * Moves the (already renamed) file into its configured destination directory.
     *
     * <p>The destination is {@code destinationBasePath} exactly as provided — which
     * is the resolved {@code SourceLocation.localPath} for this file. No subfolder
     * routing is applied; the file is dumped directly into its own local path.
     *
     * @param file The file to move (already renamed)
     * @param fileName The new filename
     * @param destinationBasePath The destination directory (the file's local path)
     * @return true if move succeeded, false otherwise
     */
    private boolean moveFileToDestination(File file, String fileName, String destinationBasePath) {
        log.info("[FileRename] Attempting to move file: {} to destination: {}", fileName, destinationBasePath);

        if (destinationBasePath == null || destinationBasePath.isBlank()) {
            log.warn("[FileRename] MOVE SKIP - No destination path provided for file: {}", fileName);
            return false;
        }

        // The destination is the file's configured local path as-is — no hardcoded
        // subfolder routing. destinationBasePath is the resolved SourceLocation.localPath.
        String fullDestinationPath = destinationBasePath;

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
