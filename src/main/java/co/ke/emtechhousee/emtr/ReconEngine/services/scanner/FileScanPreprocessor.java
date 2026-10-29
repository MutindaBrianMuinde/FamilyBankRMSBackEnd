package co.ke.emtechhousee.emtr.ReconEngine.services.scanner;

import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig.FileType;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.repository.FileConfigRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleSession;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.SourceLocation;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Repository.SourceLocationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.*;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Runs the duplicate-cleanup scan for every core FileConfig on a module where
 * {@code ModuleType.scanCoreFiles} is enabled. Resolves file paths directly
 * from the entity graph — ModuleType → GlMaintenance → FileConfig →
 * SourceLocation — with no dependency on TransactionFilePreview.
 *
 * <h3>Archive direction</h3>
 * The cleaned file is written <b>to the original local path</b> so the
 * existing reconciliation pipeline finds it exactly where it always looked.
 * The untouched raw file is archived under a sibling {@code scanned_files/}
 * folder, kept for audit and for the next day's comparison. For CSV inputs,
 * the removed rows are written to a sibling {@code _duplicates.csv} inside
 * the same archive folder. For XLSX inputs, the removed rows become a
 * {@code Duplicates} sheet inside the cleaned workbook.
 *
 * <h3>Previous-day fallback</h3>
 * When yesterday's file is missing or contains no data rows (e.g. weekends
 * and public holidays), the preprocessor walks back day by day, up to
 * {@link #MAX_LOOKBACK_DAYS}, and offers every candidate to the scanner.
 * The scanner uses the first candidate that actually has data, so a Monday
 * run against an empty Sunday file falls back to Saturday automatically.
 *
 * <h3>Idempotency</h3>
 * Re-running on the same date re-uses the archived raw as the scan input.
 * This makes the stage safe against partial failures (archive succeeded but
 * the write failed): the next attempt resumes from the archived raw and
 * produces the cleaned file without ever touching the raw again.
 *
 * <h3>Previous-day comparison</h3>
 * Each candidate is resolved to its archived raw when present, never to its
 * cleaned copy. This is required for correctness: yesterday's cleaned copy
 * has already moved some rows into its own duplicates location, and
 * comparing against it would silently miss genuine repeats.
 *
 * <p>Fail-open: a scan failure on any single file is logged and skipped. If
 * the raw has already been archived, the file is restored to its original
 * location so the reader can still open it. Reconciliation then proceeds
 * against the (restored) raw copy.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class FileScanPreprocessor {

    /**
     * Sibling folder that holds the archived raw file and, for CSV inputs,
     * the {@code _duplicates.csv} file. The reader ignores this folder — it
     * only looks at the local path.
     */
    private static final String SCAN_ARCHIVE_DIR = "scanned_files";

    /**
     * How far back to walk when the most recent previous files are missing
     * or empty. Ten days comfortably covers any weekend + public holiday
     * cluster in Kenya (longest realistic gap is ~4–5 days).
     */
    private static final int MAX_LOOKBACK_DAYS = 10;

    private final FileConfigRepository fileConfigRepository;
    private final SourceLocationRepository sourceLocationRepository;
    private final FileDuplicateScannerService scanner;

    // ───────────────────────────── entry point ────────────────────────────

    public void preprocessIfEnabled(ModuleType moduleType,
                                    String reconDateStr,
                                    ModuleSession session) {

        List<FileConfig> scanConfigs =
                fileConfigRepository.findScanEnabledByModuleType(moduleType.getId(), FileType.CORE);

        if (scanConfigs.isEmpty()) {
            log.debug("scanFile: no scan-enabled core configs for module={} — skipping",
                      moduleType.getModuleName());
            return;
        }

        LocalDate today;
        try {
            today = LocalDate.parse(reconDateStr);
        } catch (Exception e) {
            log.warn("scanFile: cannot parse {} as yyyy-MM-dd — skipping scan stage",
                     reconDateStr);
            return;
        }

        log.info("scanFile: module={} | {} scan-enabled config(s) | today={} | lookback={}d",
                 moduleType.getModuleName(), scanConfigs.size(), reconDateStr, MAX_LOOKBACK_DAYS);

        for (FileConfig fc : scanConfigs) {
            GlMaintenance gl = fc.getGlMaintenance();
            String glName = gl != null ? gl.getGlName() : "(unknown)";

            try {
                scanOneFile(fc, gl, today, session);
            } catch (Exception e) {
                log.error("scanFile: FAILED for GL={} config={} — reconciliation " +
                          "will use whatever is at the original path",
                          glName, fc.getFileName(), e);
            }
        }
    }

    // ───────────────────────────── per-file orchestration ─────────────────

    private void scanOneFile(FileConfig fc,
                             GlMaintenance gl,
                             LocalDate today,
                             ModuleSession session) throws Exception {

        List<SourceLocation> locations =
                sourceLocationRepository.findAllByReconFileConfig_Id(fc.getId());

        if (locations.isEmpty()) {
            log.warn("scanFile: no SourceLocation bound to FileConfig id={} (GL={}) — skipping",
                     fc.getId(), gl.getGlName());
            return;
        }

        SourceLocation hit = null;
        Path todayPath = null;

        for (SourceLocation sl : locations) {
            Path candidate = buildPath(sl, fc, today);
            if (candidate == null) continue;

            Path archivedCandidate = archivePathFor(candidate);
            boolean todayExists    = Files.exists(candidate);
            boolean archivedExists = archivedCandidate != null && Files.exists(archivedCandidate);

            if (todayExists || archivedExists) {
                todayPath = candidate;
                hit = sl;
                break;
            }
        }

        if (todayPath == null) {
            log.warn("scanFile: neither today's file nor its archive found for " +
                     "GL={} config={} date={} — skipping",
                     gl.getGlName(), fc.getFileName(), today);
            return;
        }

        Path archivedRaw = archivePathFor(todayPath);

        // ── Step 1: ensure the raw file is archived ──
        Path rawInput;
        if (Files.exists(archivedRaw)) {
            rawInput = archivedRaw;
            log.debug("scanFile: re-run detected — using archived raw at {}", archivedRaw);
        } else {
            moveFile(todayPath, archivedRaw);
            rawInput = archivedRaw;
            log.info("scanFile: archived raw file to {}", archivedRaw);
        }

        // ── Step 2: build the ordered previous-day candidate list ──
        List<Path> previousCandidates = buildPreviousCandidates(hit, fc, today);

        // ── Step 3: decide where the removed rows will land ──
        Path duplicatesPath = duplicatesPathFor(todayPath);

        log.info("scanFile: GL={} | raw={} | candidates={} | output={} | duplicates={}",
                 gl.getGlName(), rawInput, previousCandidates.size(), todayPath, duplicatesPath);

        // ── Step 4: scan raw → cleaned, writing straight to the original path ──
        try {
            FileDuplicateScannerService.ScanResult result =
                    scanner.scanAndDeduplicate(rawInput, previousCandidates, todayPath, duplicatesPath);

            log.info("scanFile: GL={} | kept={} | duplicates={} | cleaned file at {} | duplicates at {}",
                     gl.getGlName(), result.keptRows(), result.duplicateRows(),
                     todayPath, duplicatesPath);

        } catch (Exception scanFailure) {
            log.error("scanFile: scan failed for GL={} — restoring raw to {} " +
                      "so reconciliation can proceed",
                      gl.getGlName(), todayPath, scanFailure);
            if (!Files.exists(todayPath) && Files.exists(archivedRaw)) {
                try {
                    moveFile(archivedRaw, todayPath);
                } catch (Exception restoreFailure) {
                    log.error("scanFile: could not restore raw to {}",
                              todayPath, restoreFailure);
                }
            }
            throw scanFailure;
        }
    }

    // ───────────────────────────── candidate building ─────────────────────

    /**
     * Builds an ordered list of candidate previous files, starting from
     * {@code today - 1} and walking back up to {@link #MAX_LOOKBACK_DAYS}.
     * Each candidate is resolved to its archived raw under {@code scanned_files/}
     * when present — this is what keeps the comparison correct after the
     * previous day has itself been cleaned.
     *
     * <p>The scanner uses the first candidate in this list that exists and
     * contains data. Missing, empty, and unreadable candidates are skipped
     * in order.
     */
    private List<Path> buildPreviousCandidates(SourceLocation sl,
                                                FileConfig fc,
                                                LocalDate today) {
        List<Path> candidates = new ArrayList<>(MAX_LOOKBACK_DAYS);
        if (sl == null || fc == null) return candidates;

        for (int i = 1; i <= MAX_LOOKBACK_DAYS; i++) {
            LocalDate candidateDate = today.minusDays(i);
            Path rawPath = buildPath(sl, fc, candidateDate);
            if (rawPath == null) continue;
            candidates.add(resolvePreviousRaw(rawPath));
        }
        return candidates;
    }

    // ───────────────────────────── path building ──────────────────────────

    private Path buildPath(SourceLocation sl, FileConfig fc, LocalDate date) {
        if (sl == null || fc == null) return null;

        String base = sl.getLocalPath();
        if (base == null || base.isBlank()) {
            log.debug("scanFile: SourceLocation id={} has no localPath — cannot resolve",
                      sl.getId());
            return null;
        }

        String resolvedName = resolveFileName(fc, date);
        if (resolvedName == null) return null;

        return Paths.get(base).resolve(resolvedName);
    }

    private Path archivePathFor(Path original) {
        if (original == null) return null;
        Path parent = original.getParent();
        if (parent == null) return null;
        return parent.resolve(SCAN_ARCHIVE_DIR).resolve(original.getFileName().toString());
    }

    /**
     * {@code A01040002_09092026.csv} → {@code scanned_files/A01040002_09092026_duplicates.csv}
     */
    private Path duplicatesPathFor(Path original) {
        if (original == null) return null;
        Path parent = original.getParent();
        if (parent == null) return null;

        String fileName = original.getFileName().toString();
        int dot = fileName.lastIndexOf('.');
        String duplicatesName = (dot > 0)
                ? fileName.substring(0, dot) + "_duplicates" + fileName.substring(dot)
                : fileName + "_duplicates";

        return parent.resolve(SCAN_ARCHIVE_DIR).resolve(duplicatesName);
    }

    /**
     * If the file has already been archived under {@code scanned_files/}, use
     * that as the input. This guarantees comparisons always use the TRUE
     * previous-day data, never a cleaned copy that moved some rows out.
     */
    private Path resolvePreviousRaw(Path originalPath) {
        if (originalPath == null) return null;
        Path archived = archivePathFor(originalPath);
        return (archived != null && Files.exists(archived)) ? archived : originalPath;
    }

    private String resolveFileName(FileConfig fc, LocalDate date) {
        String name = fc.getFileName();
        if (name == null || name.isBlank()) return null;

        boolean hasDate = Boolean.TRUE.equals(fc.getFileHasDate());

        if (hasDate) {
            String formatted = formatDate(date, fc.getFileDateFormat());
            if (formatted == null) return null;

            if (name.contains("{}")) {
                name = name.replace("{}", formatted);
            } else if (name.contains("{date}")) {
                name = name.replace("{date}", formatted);
            } else if (!name.contains(formatted)) {
                name = name + formatted;
            }
        }

        String ext = fc.getFileExtension();
        if (ext != null && !ext.isBlank()) {
            String suffix = ext.startsWith(".") ? ext : "." + ext;
            if (!name.toLowerCase().endsWith(suffix.toLowerCase())) {
                name = name + suffix;
            }
        }
        return name;
    }

    private String formatDate(LocalDate date, String pattern) {
        try {
            String fmt = (pattern == null || pattern.isBlank()) ? "ddMMyyyy" : pattern;
            return DateTimeFormatter.ofPattern(fmt).format(date);
        } catch (Exception e) {
            log.warn("scanFile: cannot format {} with pattern {}", date, pattern, e);
            return null;
        }
    }

    // ───────────────────────────── file moves ─────────────────────────────

    private void moveFile(Path src, Path dst) throws IOException {
        Files.createDirectories(dst.getParent());
        try {
            Files.move(src, dst, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(src, dst, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}