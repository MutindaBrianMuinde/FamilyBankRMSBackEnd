package co.ke.emtechhousee.emtr.Settlements.visa.service;

import co.ke.emtechhousee.emtr.Utils.GPGdecription.GpgDecryptionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Handles GPG decryption and file preparation for Visa settlement files.
 *
 * <p><b>VSS1 (Morning):</b>
 * <ol>
 *   <li>Scan the VSS1 folder for a file matching {@code dd.MM.yyyy-Morning.zip.gpg} for the given date.</li>
 *   <li>Find the GPG secret-key file (any non-archive {@code .gpg}/{@code .asc}) in the same folder.</li>
 *   <li>Decrypt → extract ZIP into the same folder.</li>
 *   <li>Rename {@code VSS.txt} → {@code VSS1_{ddMMyyyy}.txt} and move it to the VSS1 folder root.</li>
 *   <li>Delete the extracted sub-folder and any other leftover files.</li>
 * </ol>
 *
 * <p><b>VSS (Afternoon / Evening):</b>
 * <ol>
 *   <li>Scan the VSS folder for a file matching {@code dd.MM.yyyy-Afternoon.zip.gpg} for the given date.</li>
 *   <li>Use the GPG key file from the VSS1 folder.</li>
 *   <li>Decrypt → extract ZIP into the same folder.</li>
 *   <li>Rename the three required files and move them to the VSS folder root.</li>
 *   <li>Delete the extracted sub-folder and any other leftover files.</li>
 * </ol>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class VisaFilePreparationService {

    /**
     * Passphrase for the Visa GPG private key.
     * Configured in application.yml under {@code visa.decryption.passphrase}.
     */
    @Value("${visa.decryption.passphrase}")
    private String passphrase;

    /**
     * Pattern that matches any date-prefixed encrypted archive:
     * {@code dd.MM.yyyy-(Morning|Afternoon).zip.gpg}
     * Used both to locate the archive (with a date-specific variant) and to
     * exclude archives when scanning for the key file.
     */
    private static final Pattern ENCRYPTED_FILE_PATTERN =
            Pattern.compile("^\\d{2}\\.\\d{2}\\.\\d{4}-(Morning|Afternoon)\\.zip\\.gpg$",
                    Pattern.CASE_INSENSITIVE);

    private final GpgDecryptionService gpgDecryptionService;

    // ─────────────────────────────────────────────────────────────────────────
    // Public entry points
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Decrypts and prepares VSS1 (Morning) files.
     *
     * @param vss1FolderPath the configured local path for VSS1 files
     * @param settlementDate yyyy-MM-dd, e.g. "2026-03-04"
     * @return absolute path of the renamed {@code VSS1_ddMMyyyy.txt} file
     */
    public String prepareVss1(String vss1FolderPath, String settlementDate) {
        String dateTag       = convertDate(settlementDate);           // "04032026"
        String ddMMyyyy      = toDdMmYyyy(settlementDate);            // "04.03.2026"
        // Date-specific pattern: exactly "04.03.2026-Morning.zip.gpg"
        Pattern datePattern  = buildDatePattern(ddMMyyyy, "Morning");

        File folder          = validateFolder(vss1FolderPath, "VSS1 morning");
        String keyPath       = findKeyFile(folder);                   // throws if missing

        File encryptedFile   = findEncryptedFile(folder, datePattern, ddMMyyyy, "Morning (VSS1)");

        log.info("[VisaFilePrep] Decrypting VSS1 morning file: {}", encryptedFile.getAbsolutePath());
        List<String> extracted = decrypt(encryptedFile, keyPath, vss1FolderPath);

        File vssTxt = findFile(extracted, "VSS.txt");
        if (vssTxt == null) {
            throw new IllegalStateException(
                    "VSS.txt not found inside decrypted VSS1 morning archive: " + encryptedFile.getName());
        }

        String newName = "VSS1_" + dateTag + ".txt";
        Path target    = Paths.get(vss1FolderPath, newName);
        moveAndRename(vssTxt.toPath(), target);

        deleteExtracted(extracted, vssTxt, Paths.get(vss1FolderPath));

        log.info("[VisaFilePrep] VSS1 morning prepared: {}", target.toAbsolutePath());
        return target.toAbsolutePath().toString();
    }

    /**
     * Decrypts and prepares VSS (Afternoon / Evening) files.
     *
     * @param vssFolderPath  the configured local path for VSS files
     * @param vss1FolderPath the configured local path for VSS1 files (key is stored here)
     * @param settlementDate yyyy-MM-dd
     * @return list of absolute paths of the three prepared files
     */
    public List<String> prepareVss(String vssFolderPath, String vss1FolderPath, String settlementDate) {
        String dateTag      = convertDate(settlementDate);
        String ddMMyyyy     = toDdMmYyyy(settlementDate);
        Pattern datePattern = buildDatePattern(ddMMyyyy, "Afternoon");

        File folder         = validateFolder(vssFolderPath, "VSS afternoon");
        File vss1Folder     = validateFolder(vss1FolderPath, "VSS1 (key source)");
        String keyPath      = findKeyFile(vss1Folder);

        File encryptedFile  = findEncryptedFile(folder, datePattern, ddMMyyyy, "Afternoon (VSS)");

        log.info("[VisaFilePrep] Decrypting VSS afternoon file: {}", encryptedFile.getAbsolutePath());
        List<String> extracted = decrypt(encryptedFile, keyPath, vssFolderPath);

        String[][] mapping = {
                {"VSS.txt",                             "VSS_"  + dateTag + ".txt"},
                {"SMS.txt",                             "SMS_"  + dateTag + ".txt"},
                {"FBLK VISA INCOMING TRANSACTIONS.csv", "FBLK_VISA_INCOMING_TRANSACTIONS_" + dateTag + ".csv"}
        };

        Path targetDir = Paths.get(vssFolderPath);
        java.util.List<String> prepared = new java.util.ArrayList<>();

        for (String[] pair : mapping) {
            File src = findFile(extracted, pair[0]);
            if (src == null) {
                throw new IllegalStateException(
                        "'" + pair[0] + "' not found inside decrypted VSS afternoon archive: "
                                + encryptedFile.getName());
            }
            Path target = targetDir.resolve(pair[1]);
            moveAndRename(src.toPath(), target);
            prepared.add(target.toAbsolutePath().toString());
            log.info("[VisaFilePrep] VSS afternoon file prepared: {}", target.toAbsolutePath());
        }

        deleteExtractedAll(extracted, targetDir);
        return prepared;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Helpers — date conversion
    // ─────────────────────────────────────────────────────────────────────────

    /** "2026-03-04" → "04.03.2026" */
    private String toDdMmYyyy(String settlementDate) {
        try {
            Date d = new SimpleDateFormat("yyyy-MM-dd").parse(settlementDate);
            return new SimpleDateFormat("dd.MM.yyyy").format(d);
        } catch (Exception e) {
            throw new IllegalArgumentException("Invalid settlement date: " + settlementDate);
        }
    }

    /** "2026-03-04" → "04032026" (used as file suffix) */
    private String convertDate(String settlementDate) {
        try {
            Date d = new SimpleDateFormat("yyyy-MM-dd").parse(settlementDate);
            return new SimpleDateFormat("ddMMyyyy").format(d);
        } catch (Exception e) {
            throw new IllegalArgumentException("Invalid settlement date: " + settlementDate);
        }
    }

    /**
     * Builds a date-specific pattern for the encrypted archive, e.g.:
     * {@code ^04\.03\.2026-Morning\.zip\.gpg$}
     */
    private Pattern buildDatePattern(String ddMMyyyy, String session) {
        // Escape the dots in the date so "04.03.2026" is not treated as regex wildcards
        String escapedDate = Pattern.quote(ddMMyyyy);
        return Pattern.compile(
                "^" + escapedDate + "-" + Pattern.quote(session) + "\\.zip\\.gpg$",
                Pattern.CASE_INSENSITIVE);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Helpers — file location
    // ─────────────────────────────────────────────────────────────────────────

    /** Validates folder exists and returns the File. */
    private File validateFolder(String path, String label) {
        File f = new File(path);
        if (!f.exists() || !f.isDirectory()) {
            throw new IllegalStateException(
                    "Configured folder for " + label + " does not exist: " + path);
        }
        return f;
    }

    /**
     * Scans {@code folder} for a file whose name matches the date-specific
     * {@code datePattern}. Uses {@link #ENCRYPTED_FILE_PATTERN} as a sanity check
     * to confirm any match is indeed an encrypted archive.
     *
     * @throws IllegalStateException if no matching encrypted file is found
     */
    private File findEncryptedFile(File folder, Pattern datePattern, String ddMMyyyy, String label) {
        File[] candidates = folder.listFiles(f -> {
            if (!f.isFile()) return false;
            String name = f.getName();
            // Must match the date-specific pattern AND the general encrypted-archive pattern
            return datePattern.matcher(name).matches()
                    && ENCRYPTED_FILE_PATTERN.matcher(name).matches();
        });
        if (candidates == null || candidates.length == 0) {
            throw new IllegalStateException(
                    "Encrypted file for " + label + " not found in: " + folder.getAbsolutePath()
                            + " — expected a file named like '" + ddMMyyyy + "-" + label.split(" ")[0] + ".zip.gpg'");
        }
        log.info("[VisaFilePrep] Found encrypted file: {}", candidates[0].getAbsolutePath());
        return candidates[0];
    }

    /**
     * Finds the GPG secret-key file in a folder.
     * The key is any {@code .gpg} or {@code .asc} file whose name does NOT match
     * the general encrypted-archive pattern (so it cannot be a settlement archive).
     */
    private String findKeyFile(File folder) {
        File[] candidates = folder.listFiles(f -> {
            if (!f.isFile()) return false;
            String n = f.getName().toLowerCase();
            return (n.endsWith(".gpg") || n.endsWith(".asc"))
                    && !ENCRYPTED_FILE_PATTERN.matcher(f.getName()).matches();
        });
        if (candidates == null || candidates.length == 0) {
            throw new IllegalStateException(
                    "Decryption key missing: no GPG key file (.gpg/.asc) found in: "
                            + folder.getAbsolutePath());
        }
        log.info("[VisaFilePrep] Using key file: {}", candidates[0].getAbsolutePath());
        return candidates[0].getAbsolutePath();
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Helpers — decryption & file ops
    // ─────────────────────────────────────────────────────────────────────────

    /** Runs GPG decryption and returns extracted file paths. */
    private List<String> decrypt(File encryptedFile, String keyPath, String targetDir) {
        try {
            List<String> paths = gpgDecryptionService.decryptFile(
                    encryptedFile, keyPath, passphrase, targetDir);
            if (paths.isEmpty()) {
                throw new IllegalStateException(
                        "Decryption of '" + encryptedFile.getName() + "' produced no output files.");
            }
            return paths;
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException(
                    "Failed to decrypt '" + encryptedFile.getName() + "': " + e.getMessage(), e);
        }
    }

    /** Finds a file by name (case-insensitive) among a list of extracted paths. */
    private File findFile(List<String> paths, String name) {
        return paths.stream()
                .map(File::new)
                .filter(f -> f.isFile() && f.getName().equalsIgnoreCase(name))
                .findFirst()
                .orElse(null);
    }

    /** Moves / renames a file, overwriting any existing target. */
    private void moveAndRename(Path source, Path target) {
        try {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) {
            throw new IllegalStateException(
                    "Failed to rename/move '" + source + "' to '" + target + "': " + e.getMessage(), e);
        }
    }

    /**
     * Deletes all extracted paths EXCEPT the one kept, then removes any
     * now-empty sub-directories under {@code targetDir}.
     */
    private void deleteExtracted(List<String> extracted, File kept, Path targetDir) {
        for (String p : extracted) {
            File f = new File(p);
            if (f.isFile() && !f.getAbsolutePath().equals(kept.getAbsolutePath())) {
                safeDelete(f);
            }
        }
        deleteEmptySubDirs(targetDir);
    }

    /**
     * Deletes extracted files that are still inside a sub-folder (i.e., not yet
     * moved to {@code targetDir}), then removes sub-directories.
     */
    private void deleteExtractedAll(List<String> extracted, Path targetDir) {
        for (String p : extracted) {
            File f = new File(p);
            if (f.isFile() && !f.getParentFile().toPath().equals(targetDir)) {
                safeDelete(f);
            }
        }
        deleteEmptySubDirs(targetDir);
    }

    /** Recursively deletes all sub-directories under {@code root}. */
    private void deleteEmptySubDirs(Path root) {
        File[] subs = root.toFile().listFiles(File::isDirectory);
        if (subs == null) return;
        for (File sub : subs) deleteDirectoryRecursive(sub);
    }

    private void deleteDirectoryRecursive(File dir) {
        File[] children = dir.listFiles();
        if (children != null) {
            for (File c : children) {
                if (c.isDirectory()) deleteDirectoryRecursive(c);
                else safeDelete(c);
            }
        }
        if (!dir.delete()) log.warn("[VisaFilePrep] Could not delete directory: {}", dir.getAbsolutePath());
        else               log.info("[VisaFilePrep] Deleted directory: {}", dir.getAbsolutePath());
    }

    private void safeDelete(File f) {
        if (f.delete()) log.info("[VisaFilePrep] Deleted: {}", f.getAbsolutePath());
        else            log.warn("[VisaFilePrep] Could not delete: {}", f.getAbsolutePath());
    }
}
