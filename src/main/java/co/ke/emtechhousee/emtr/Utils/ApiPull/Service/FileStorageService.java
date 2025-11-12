package co.ke.emtechhousee.emtr.Utils.ApiPull.Service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;

@Service
@Slf4j
public class FileStorageService {
    public String saveRawResponse(byte[] data, String basePath, String filename) throws IOException {
        if (basePath == null || basePath.isBlank()) {
            log.error("File storage failed: Base storage path is null or empty in the source_location configuration.");
            throw new IOException("Base storage path is not configured.");
        }
        Path directory = Paths.get(basePath);
        Files.createDirectories(directory);
        Path filePath = directory.resolve(filename);
        Files.write(filePath, data, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
        log.info("Successfully saved file to: {}", filePath.toAbsolutePath());
        return filePath.toAbsolutePath().toString();
    }
}