package co.ke.emtechhousee.emtr.Utils.Sftp.handler;

import co.ke.emtechhousee.emtr.Utils.Sftp.enums.ConflictPolicy;
import co.ke.emtechhousee.emtr.exceptions.api.ApiException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.*;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Set;

@Slf4j
@Component
public class FileConflictHandler {

    public enum Outcome { DOWNLOADED, SKIPPED, REPLACED, MERGED, BACKED_UP_AND_REPLACED }

    private static final Set<String> APPENDABLE_EXTENSIONS =
            Set.of("txt", "csv", "tsv", "psv", "log", "dat");

    public void validate(ConflictPolicy policy, Path localFile) {
        if (policy == ConflictPolicy.MERGE && !isAppendable(localFile)) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "MERGE is only supported for plain-text files " + APPENDABLE_EXTENSIONS
                            + ". Cannot merge: " + localFile.getFileName(),
                    "MERGE_NOT_SUPPORTED");
        }
    }

    public Outcome apply(ConflictPolicy policy, Path localFile, Path downloaded) throws IOException {
        switch (policy) {
            case REPLACE:
                moveInto(downloaded, localFile);
                log.info("Replaced existing file: {}", localFile);
                return Outcome.REPLACED;

            case BACKUP_REPLACE:
                Path backup = backupPath(localFile);
                Files.move(localFile, backup, StandardCopyOption.ATOMIC_MOVE);
                try {
                    moveInto(downloaded, localFile);
                } catch (IOException e) {
                    Files.move(backup, localFile, StandardCopyOption.ATOMIC_MOVE); // restore original
                    throw e;
                }
                log.info("Backed up {} -> {} and replaced", localFile, backup);
                return Outcome.BACKED_UP_AND_REPLACED;

            case MERGE:
                append(localFile, downloaded);
                log.info("Appended remote content to existing file: {}", localFile);
                return Outcome.MERGED;

            default:
                throw new IllegalArgumentException("Policy not handled here: " + policy);
        }
    }

    private void append(Path localFile, Path downloaded) throws IOException {
        Path merged = localFile.resolveSibling(localFile.getFileName() + ".merge");
        try {
            Files.copy(localFile, merged, StandardCopyOption.REPLACE_EXISTING);

            if (Files.size(merged) > 0 && !endsWithNewline(merged)) {
                Files.write(merged, System.lineSeparator().getBytes(), StandardOpenOption.APPEND);
            }

            try (var in = Files.newInputStream(downloaded);
                 var out = Files.newOutputStream(merged, StandardOpenOption.APPEND)) {
                in.transferTo(out);
            }

            Files.move(merged, localFile,
                    StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            Files.deleteIfExists(downloaded);
        } catch (IOException e) {
            Files.deleteIfExists(merged);
            throw e;
        }
    }

    private boolean endsWithNewline(Path file) throws IOException {
        try (RandomAccessFile raf = new RandomAccessFile(file.toFile(), "r")) {
            raf.seek(raf.length() - 1);
            int last = raf.read();
            return last == '\n' || last == '\r';
        }
    }

    private boolean isAppendable(Path file) {
        String name = file.getFileName().toString().toLowerCase(Locale.ENGLISH);
        int dot = name.lastIndexOf('.');
        return dot > -1 && APPENDABLE_EXTENSIONS.contains(name.substring(dot + 1));
    }

    private Path backupPath(Path localFile) {
        String stamp = new SimpleDateFormat("yyyyMMddHHmmss").format(new Date());
        return localFile.resolveSibling(localFile.getFileName() + ".bak_" + stamp);
    }

    private void moveInto(Path from, Path to) throws IOException {
        Files.move(from, to, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }
}