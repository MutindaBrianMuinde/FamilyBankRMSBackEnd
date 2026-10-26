package co.ke.emtechhousee.emtr.Utils.Sftp.components;

import co.ke.emtechhousee.emtr.exceptions.custom.ResourceValidationException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

@Slf4j
@Component
@RequiredArgsConstructor
public class LocalPathValidator {

    private final PathResolver pathResolver;

    public void ensurePath(String pathTemplate, String resolvedLocalPath) {
        Path target = Paths.get(resolvedLocalPath).normalize();

        if (Files.isDirectory(target)) {
            log.debug("Local path already exists: {}", target);
            return;
        }

        String staticPrefixStr = pathResolver.staticPrefix(pathTemplate);
        if (staticPrefixStr == null || staticPrefixStr.isBlank()) {
            log.warn("Path template has no static prefix — will attempt full mkdir: {}", pathTemplate);
            createDirectories(target, resolvedLocalPath);
            return;

        }

        Path staticBase = Paths.get(staticPrefixStr).normalize();

        if (!Files.isDirectory(staticBase)) {
            throw new ResourceValidationException(
                    "Configured local base path does not exist: [" + staticBase + "]. " +
                            "Please verify the localPath configuration for this source location. " +
                            "Resolved full path was: [" + resolvedLocalPath + "]"
            );
        }

        log.debug("Static base exists: {}. Will create missing segments up to: {}", staticBase, target);
        createSegmentsFromBase(staticBase, target, resolvedLocalPath);
    }


    private void createSegmentsFromBase(Path base, Path target, String resolvedLocalPath) {
        Path relative;
        try {
            relative = base.relativize(target);
        } catch (IllegalArgumentException e) {
            log.error("Resolved local path [{}] is not under static base [{}]. " +
                    "Check your localPath template configuration.", target, base);
            throw new ResourceValidationException(
                    "Resolved local path [" + resolvedLocalPath + "] is not under the configured " +
                            "base directory [" + base + "]. Please review localPath configuration."
            );
        }

        Path current = base;
        for (int i = 0; i < relative.getNameCount(); i++) {
            current = current.resolve(relative.getName(i));
            if (!Files.isDirectory(current)) {
                log.info("Creating local directory: {}", current);
                File dir = current.toFile();
                if (!dir.mkdir()) {
                    // Check again — a concurrent process may have created it between our check and mkdir.
                    if (!Files.isDirectory(current)) {
                        throw new ResourceValidationException(
                                "Failed to create local directory: [" + current + "]. " +
                                        "Check filesystem permissions."
                        );
                    }
                }
            }
        }

        log.info("Local path ready: {}", target);
    }

    private void createDirectories(Path target, String resolvedLocalPath) {
        try {
            Files.createDirectories(target);
            log.info("Created full directory path: {}", target);
        } catch (Exception e) {
            throw new ResourceValidationException(
                    "Failed to create local directory path [" + resolvedLocalPath + "]: " + e.getMessage());
        }
    }
}
