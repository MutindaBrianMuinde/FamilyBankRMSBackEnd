package co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Service;

import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.enums.ReconType;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.DTOs.SourceLocationConfigDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.DTOs.SourceLocationFileConfigDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Repository.SourceLocationRepository;
import co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileConfig.ReconFileConfig;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class NostroFolderService {
    private final SourceLocationRepository sourceLocationRepository;
    private final GlMaintenanceRepository glMaintenanceRepository;

    @Scheduled(cron ="${folder.cron.nostro}") // Run every night at 12:01AM
//    @Scheduled(cron ="0 */2 * * * ?") // Run every 2 minutes (for testing)
    public void createNostroFolders() {
        log.info("Scheduled Nostro Folder Creation Initialized at {}", LocalDateTime.now());

        Set<Long> glIds = glMaintenanceRepository.findGlIdsUnderGivenReconType(ReconType.NOSTROS);

        if (glIds == null || glIds.isEmpty()) {
            log.info("No GLs found for recon type {}", ReconType.NOSTROS);
            return;
        }

        Set<SourceLocationFileConfigDTO> distinctThirdPartySources = sourceLocationRepository.findDistinctThirdParty(glIds);
        Set<SourceLocationConfigDTO> distinctCoreSources = sourceLocationRepository.findDistinctCore(glIds);

        LocalDate yesterday = LocalDate.now().minusDays(1);
        Set<Path> directoriesToCreate = new HashSet<>();

        //Third-party
        for (SourceLocationFileConfigDTO source : distinctThirdPartySources) {
            String date = formatDate(yesterday, source.getFileDateFormat());
            Path path = Path.of(source.getLocalPath(), source.getFileName() + date);
            directoriesToCreate.add(path);
        }

        //Core
        for (SourceLocationConfigDTO source : distinctCoreSources) {
            String date = formatDate(yesterday, source.getFileDateFormat());
            Path path = Path.of(source.getLocalPath() + date);
            directoriesToCreate.add(path);
        }

        for (Path path : directoriesToCreate) {
            createDirectory(path);
        }

    }

    private static void createDirectory(Path path) {
        try {
            Files.createDirectories(path);

            try {
                Set<PosixFilePermission> perms = PosixFilePermissions.fromString("rwxrwxrwx");
                Files.setPosixFilePermissions(path, perms);
                log.info("Directory created (full rights): {}", path);

            } catch (UnsupportedOperationException ignored) {
                log.info("Directory created (normal rights): {}", path);

            } catch (IOException e) {
                log.warn("Directory \"{}\" created but failed to set full permissions: {}", path, e.getMessage());
            }

        } catch (Exception e) {
            log.error("Failed to create directory: {}", path, e);
        }
    }

    private String formatDate(LocalDate date, String pattern) {
        return date.format(DateTimeFormatter.ofPattern(pattern));
    }

}
