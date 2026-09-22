package co.ke.emtechhousee.emtr.ReconEngine.services.scanner;

import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.repository.FileConfigRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleSession;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.SourceLocation;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Repository.SourceLocationRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig.FileType;


import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.*;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Runs the duplicate-cleanup scan for every FileConfig on a module whose
 * {@code scanFile} flag is enabled. Resolves file paths directly from the
 * entity graph — ModuleType → GlMaintenance → FileConfig → SourceLocation —
 * with no dependency on TransactionFilePreview.
 *
 * <h3>Archive direction</h3>
 * The cleaned file is written <b>to the original local path</b> so the
 * existing reconciliation pipeline finds it exactly where it always looked.
 * The untouched raw file is archived under a sibling {@code scan/} folder,
 * kept for audit and for the next day's comparison. For CSV inputs, the
 * removed rows are written to a sibling {@code _duplicates.csv} inside the
 * same {@code scan/} archive. For XLSX inputs, the removed rows become a
 * {@code Duplicates} sheet inside the cleaned workbook, so no separate
 * duplicates file is produced.
 *
 * <h3>Idempotency</h3>
 * Re-running on the same date re-uses the archived raw as the scan input.
 * This makes the stage safe against partial failures (e.g. archive succeeded
 * but the write failed): the next attempt resumes from the archived raw and
 * produces the cleaned file without ever touching the raw again.
 *
 * <h3>Previous-day comparison</h3>
 * The previous-day input is always the archived raw (when present), never
 * yesterday's cleaned copy. This is required for correctness: yesterday's
 * cleaned copy has already moved some rows into its own {@code Duplicates}
 * sheet (or sibling CSV), and comparing against it would silently miss
 * genuine repeats.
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

    private final FileConfigRepository fileConfigRepository;
    private final SourceLocationRepository sourceLocationRepository;
    private final FileDuplicateScannerService scanner;

    /**
     * Scans and cleans every scanFile-enabled FileConfig for the given module.
     * No-op when the module has no such configs.
     *
     * @param moduleType     the module being reconciled
     * @param reconDateStr   today's processing date in yyyy-MM-dd
     * @param session        resolved session (may be null for sessionless modules)
     */
    public void preprocessIfEnabled(ModuleType moduleType,
                                    String reconDateStr,
                                    ModuleSession session) {

       List<FileConfig> scanConfigs = fileConfigRepository.findScanEnabledByModuleType(moduleType.getId(), FileType.CORE);

        if (scanConfigs.isEmpty()) {
            log.debug("scanFile: no scan-enabled configs for module={} — skipping",
                      moduleType.getModuleName());
            return;
        }

        String previousDateStr = previousBusinessDate(reconDateStr);
        if (previousDateStr == null) {
            log.warn("scanFile: could not derive previous date from {} — skipping scan stage",
                     reconDateStr);
            return;
        }

        log.info("scanFile: module={} | {} scan-enabled config(s) | today={} | previous={}",
                 moduleType.getModuleName(), scanConfigs.size(),
                 reconDateStr, previousDateStr);

        for (FileConfig fc : scanConfigs) {
            GlMaintenance gl = fc.getGlMaintenance();
            String glName = gl != null ? gl.getGlName() : "(unknown)";

            try {
                scanOneFile(fc, gl, reconDateStr, previousDateStr, session);
            } catch (Exception e) {
                log.error("scanFile: FAILED for GL={} config={} — reconciliation " +
                          "will use whatever is at the original path",
                          glName, fc.getFileName(), e);
            }
        }
    }


    private void scanOneFile(FileConfig fc,
                             GlMaintenance gl,
                             String reconDateStr,
                             String previousDateStr,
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
        Path previousRawPath = null;

        for (SourceLocation sl : locations) {
            Path candidate = buildPath(sl, fc, reconDateStr);
            if (candidate == null) continue;

            Path archivedCandidate = archivePathFor(candidate);
            boolean todayExists    = Files.exists(candidate);
            boolean archivedExists = archivedCandidate != null && Files.exists(archivedCandidate);

            // Either today's file is present (first run) OR it's missing but
            // we already archived the raw on a previous failed attempt. Both
            // are valid entry conditions.
            if (todayExists || archivedExists) {
                todayPath = candidate;
                previousRawPath = buildPath(sl, fc, previousDateStr);
                hit = sl;
                break;
            }
        }

        if (todayPath == null) {
            log.warn("scanFile: neither today's file nor its archive found for " +
                     "GL={} config={} date={} — skipping",
                     gl.getGlName(), fc.getFileName(), reconDateStr);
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

        // ── Step 2: resolve the previous-day input (prefer its archived raw) ──
        Path previousPath = resolvePreviousRaw(previousRawPath);

        // ── Step 3: decide where the removed rows will land ──
        // For XLSX the scanner ignores this path (duplicates become a sheet).
        // For CSV the scanner writes the removed rows to this file.
        Path duplicatesPath = duplicatesPathFor(todayPath);

        log.info("scanFile: GL={} | raw={} | previous={} | output={} | duplicates={} | source={}",
                 gl.getGlName(), rawInput, previousPath, todayPath, duplicatesPath,
                 hit != null ? hit.getSourceType() : "?");

        // ── Step 4: scan raw → cleaned, writing straight to the original path ──
        try {
            FileDuplicateScannerService.ScanResult result =
                    scanner.scanAndDeduplicate(rawInput, previousPath, todayPath, duplicatesPath);

            log.info("scanFile: GL={} | kept={} | duplicates={} | cleaned file at {} | duplicates at {}",
                     gl.getGlName(), result.keptRows(), result.duplicateRows(),
                     todayPath, duplicatesPath);

        } catch (Exception scanFailure) {
            // Restore the raw file to the original path so the reader has
            // something to open. The archive stays in place for audit and so
            // the next retry can pick up from it.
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


    /**
     * Builds the full on-disk path for a FileConfig on a given date using the
     * base directory from SourceLocation.localPath and the file name +
     * date + extension from FileConfig.
     *
     * <p>Handles the three common shapes of FileConfig.fileName:
     * <ul>
     *   <li>Literal prefix that gets the date appended — "A01040002_" → "A01040002_09092026.xlsx"</li>
     *   <li>{@code {}} or {@code {date}} placeholder — replaced with the formatted date</li>
     *   <li>Full name with no date and no placeholder (fileHasDate=false) — used as-is</li>
     * </ul>
     */
    private Path buildPath(SourceLocation sl, FileConfig fc, String reconDateStr) {
        if (sl == null || fc == null) return null;

        String base = sl.getLocalPath();
        if (base == null || base.isBlank()) {
            log.debug("scanFile: SourceLocation id={} has no localPath — cannot resolve",
                      sl.getId());
            return null;
        }

        String resolvedName = resolveFileName(fc, reconDateStr);
        if (resolvedName == null) return null;

        return Paths.get(base).resolve(resolvedName);
    }

    /** Where the raw file for this date lives once archived. */
    private Path archivePathFor(Path original) {
        if (original == null) return null;
        Path parent = original.getParent();
        if (parent == null) return null;
        return parent.resolve(SCAN_ARCHIVE_DIR).resolve(original.getFileName().toString());
    }

    /**
     * Where the removed rows for a CSV input land. Lives in the same
     * {@code scan/} archive as the raw so it never pollutes the source
     * directory. For XLSX inputs the file is ignored by the scanner
     * (duplicates become a sheet inside the cleaned workbook), but
     * passing the path is harmless.
     *
     * <p>{@code A01040002_09092026.csv} → {@code scan/A01040002_09092026_duplicates.csv}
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
     * If yesterday's file has already been archived under {@code scan/}, use
     * that as the "previous" input. This guarantees duplicate detection always
     * compares against the TRUE previous-day file, never its cleaned copy
     * (which would have moved some rows out to its own duplicates location
     * and thereby missed genuine repeats).
     */
    private Path resolvePreviousRaw(Path previousRawPath) {
        if (previousRawPath == null) return null;
        Path archived = archivePathFor(previousRawPath);
        return (archived != null && Files.exists(archived)) ? archived : previousRawPath;
    }

    private String resolveFileName(FileConfig fc, String reconDateStr) {
        String name = fc.getFileName();
        if (name == null || name.isBlank()) return null;

        boolean hasDate = Boolean.TRUE.equals(fc.getFileHasDate());

        if (hasDate) {
            String formatted = formatDate(reconDateStr, fc.getFileDateFormat());
            if (formatted == null) return null;

            if (name.contains("{}")) {
                name = name.replace("{}", formatted);
            } else if (name.contains("{date}")) {
                name = name.replace("{date}", formatted);
            } else if (!name.contains(formatted)) {
                // Plain prefix → append the date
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

    private String formatDate(String yyyyMMdd, String pattern) {
        try {
            LocalDate d = LocalDate.parse(yyyyMMdd);
            String fmt = (pattern == null || pattern.isBlank()) ? "ddMMyyyy" : pattern;
            return DateTimeFormatter.ofPattern(fmt).format(d);
        } catch (Exception e) {
            log.warn("scanFile: cannot format date {} with pattern {}",
                     yyyyMMdd, pattern, e);
            return null;
        }
    }


    private void moveFile(Path src, Path dst) throws IOException {
        Files.createDirectories(dst.getParent());
        try {
            Files.move(src, dst, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(src, dst, StandardCopyOption.REPLACE_EXISTING);
        }
    }


    private String previousBusinessDate(String yyyyMMdd) {
        try {
            LocalDate d = LocalDate.parse(yyyyMMdd).minusDays(1);
            /*
            while (d.getDayOfWeek() == DayOfWeek.SATURDAY
                || d.getDayOfWeek() == DayOfWeek.SUNDAY) {
                d = d.minusDays(1);
            }
            */
            return d.toString();
        } catch (Exception e) {
            log.warn("scanFile: cannot parse {} as yyyy-MM-dd", yyyyMMdd, e);
            return null;
        }
    }
}