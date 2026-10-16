package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.components;

import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig.FileType;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.repository.FileConfigRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleSession;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleSessionRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.enums.ReconType;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.SourceLocation;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Repository.SourceLocationRepository;
import co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileConfig.ReconFileRepository;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig.ReconTypeFileInfo;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.GlobalFileReader;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.Balances;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.FileProcessingResult;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.TransactionRecord;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions.FileDateFormatException;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions.FileNotFoundException;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.GFRProductConfigRequest;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.utils.GlobalFileReaderUtilities;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.utils.FileRenameService;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.util.Pair;
import org.springframework.stereotype.Service;

import javax.annotation.processing.FilerException;
import java.io.File;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class TransactionFilePreview {

    private final GlobalFileReader globalFileReader;
    private final ReconFileRepository reconFileRepository;
    private final GlobalFileReaderUtilities fileReaderUtilities;
    private final FileConfigRepository fileConfigRepository;
    private final SourceLocationRepository sourceLocationRepository;
    private final ModuleSessionRepository moduleSessionRepository;
    private final FileRenameService fileRenameService;
    /**
     * Process reconciliation file and extract transactions.
     * This method loads configurations from the database and processes files.
     * 
     * @param sourceType Source type (SWITCH, CBS, etc.)
     * @param glMaintenanceId GL maintenance ID
     * @param reconDate Reconciliation date
     * @return List of transaction records (without balance extraction)
     */
    public List<TransactionRecord> processReconciliationFile(
            SourceType sourceType, Long glMaintenanceId, String reconDate, Long sessionId) throws FilerException, FileNotFoundException {

        // Fetch session name if sessionId is provided
        String sessionName = null;
        if (sessionId != null) {
            ModuleSession moduleSession = moduleSessionRepository.findById(sessionId)
                    .orElseThrow(() -> new ResourceNotFoundException("Module session not found"));
            sessionName = moduleSession.getSessionName();
//            log.info("Using session: {} (ID: {})", sessionName, sessionId);
        }

        List<TransactionRecord> transactionRecords = new ArrayList<>();

        List<FileConfig> reconFileConfigs = fileConfigRepository.findAllByGlMaintenanceIdAndFileType(glMaintenanceId, sourceType);

        if (reconFileConfigs.isEmpty()) {
            throw new ResourceNotFoundException(sourceType + " file for selected date not available for processing");
        }

        for (FileConfig reconFileConfig : reconFileConfigs) {
            SourceLocation sourceLocation = sourceLocationRepository.findByReconFileConfigId(reconFileConfig.getId())
                    .orElseThrow(() -> new ResourceNotFoundException(
                            sourceType + " : Please configure file source location"));

            String localPath = sourceLocation.getLocalPath();

            // Resolve path with placeholders if they exist
            if (localPath.contains("{")) {
                localPath = resolvePath(localPath, reconDate, sessionName);
                log.info("Resolved path from '{}' to '{}'", sourceLocation.getLocalPath(), localPath);
            }

            File fileDir = new File(localPath);
            if (!fileDir.isDirectory() || !fileDir.exists()) {
                throw new RuntimeException("Directory not found: " + fileDir.getAbsolutePath());
            }

            // Rename files if enabled on source location (before listing)
            if (Boolean.TRUE.equals(sourceLocation.getRenameFilesEnabled())) {
                Boolean moveEnabled = sourceLocation.getPostRenameMoveEnabled();
                String stagingPath = sourceLocation.getStagingPath();
//                log.info("[FileRename] DEBUG sourceLocation ID={}: renameFilesEnabled={}, postRenameMoveEnabled={} (class={}), stagingPath='{}', localPath='{}'",
//                        sourceLocation.getId(),
//                        sourceLocation.getRenameFilesEnabled(),
//                        moveEnabled,
//                        moveEnabled != null ? moveEnabled.getClass().getSimpleName() : "null",
//                        stagingPath,
//                        sourceLocation.getLocalPath());
                
                if (Boolean.TRUE.equals(moveEnabled) && stagingPath != null && !stagingPath.isBlank()) {
                    // Use staging path for rename+move workflow
                    File stagingDir = new File(sourceLocation.getStagingPath());
                    if (stagingDir.exists() && stagingDir.isDirectory()) {
                        log.info("[FileRename] Rename+Move enabled for source location {}, staging: {}, destination: {}", 
                                sourceLocation.getId(), stagingDir.getAbsolutePath(), localPath);
                        fileRenameService.renameAndMoveReportFiles(stagingDir, localPath, true);
                    } else {
                        log.warn("[FileRename] Staging path does not exist or is not a directory: {}, falling back to in-place rename", sourceLocation.getStagingPath());
                        fileRenameService.renameReportFiles(fileDir);
                    }
                } else {
                    // In-place rename only
                    log.info("[FileRename] Rename enabled (no move) for source location {}, scanning: {}", sourceLocation.getId(), fileDir.getAbsolutePath());
                    fileRenameService.renameReportFiles(fileDir);
                }
            }

            List<File> reconFiles;

            switch (reconFileConfig.getFileExtension().toLowerCase()) {
                case ".txt", ".csv", ".xml", ".xls", ".xlsx" -> {
                    reconFiles = listMatchingFiles(fileDir, reconFileConfig, reconDate, sessionName);
                }
                default -> throw new FilerException(
                        "Unsupported file extension: " + reconFileConfig.getFileExtension());
            }

            if (reconFiles.isEmpty()) {
                String resolvedFileName = resolveFileName(reconFileConfig.getFileName(), reconDate, sessionName);
                String dateStr = formatFileDate(reconDate, reconFileConfig.getFileDateFormat());
                log.warn("No reconciliation file found. Pattern: '{}', Resolved: '{}', Date: '{}', Extension: '{}'",
                        reconFileConfig.getFileName(), resolvedFileName, dateStr, reconFileConfig.getFileExtension());
                throw new FileNotFoundException(String.format("Recon file %s not found for date %s",
                        resolvedFileName, dateStr));
            }

            // Load configuration from database and process with action "Process"
            var transactions = globalFileReader.readTransactionsFile(
                    glMaintenanceId,
                    "Reconciliation",
                    reconFiles,
                    "Process",
                    GFRProductConfigRequest.builder().fileConfigId(reconFileConfig.getId()).sourceType(sourceType).build());

            transactions.getSecond().forEach(txn -> txn.setFileType(reconFileConfig.getFileType().name()));
            transactionRecords.addAll(transactions.getSecond());
        }

        return transactionRecords;
    }

    public FileProcessingResult processReconciliationFileWithBalances(SourceType sourceType, Long glMaintenanceId, String reconDate, Long sessionId, ModuleType moduleType) throws FilerException, FileNotFoundException {
        return processReconciliationFileWithBalances(sourceType, glMaintenanceId, reconDate, sessionId, moduleType, false);
    }

    public List<String> findMissingReconciliationFiles(SourceType sourceType, Long glMaintenanceId, String reconDate, Long sessionId, ModuleType moduleType)
            throws FilerException {
        List<String> missingFiles = new ArrayList<>();

        String sessionName = null;
        if (sessionId != null) {
            ModuleSession moduleSession = moduleSessionRepository.findById(sessionId)
                    .orElseThrow(() -> new ResourceNotFoundException("Module session not found"));
            sessionName = moduleSession.getSessionName();
        }

        List<FileConfig> reconFileConfigs;
        if (sessionId != null) {
            reconFileConfigs = fileConfigRepository.findAllByGlMaintenanceIdAndSourceTypeAndSession_IdAndStatusOrderByIdAsc(glMaintenanceId, sourceType, sessionId, true);
            if (reconFileConfigs.isEmpty()) {
                throw new ResourceNotFoundException("No file configs found for session ID: " + sessionId);
            }
        } else {
            reconFileConfigs = fileConfigRepository.findAllByGlMaintenanceIdAndSourceTypeAndSessionIsNullAndStatus(glMaintenanceId, sourceType, true);
        }

        if (reconFileConfigs.isEmpty()) {
            throw new ResourceNotFoundException(sourceType + " file for selected date not available for processing");
        }

        for (FileConfig reconFileConfig : reconFileConfigs) {
            SourceLocation sourceLocation = sourceLocationRepository.findByReconFileConfigId(reconFileConfig.getId())
                    .orElseThrow(() -> new ResourceNotFoundException(sourceType + " file configuration not found"));

            String localPath = sourceLocation.getLocalPath();

            if (localPath.contains("{")) {
                localPath = resolvePath(localPath, reconDate, sessionName);
            }

            if (Objects.equals(moduleType.getReconType(), ReconType.NOSTROS) && !sourceLocation.getLocalPath().contains("{")) {
                String dateStr = formatFileDate(reconDate, reconFileConfig.getFileDateFormat());
                localPath += dateStr;
            }

            File fileDir = new File(localPath);
            if (!fileDir.isDirectory() || !fileDir.exists()) {
                throw new ResourceNotFoundException("Directory not found: " + fileDir.getAbsolutePath());
            }

            prepareRenamedFilesForPreflight(sourceLocation, fileDir, localPath);

            List<File> reconFiles;
            switch (reconFileConfig.getFileExtension().toLowerCase()) {
                case ".txt", ".csv", ".xml", ".xls", ".xlsx" -> reconFiles = listMatchingFiles(fileDir, reconFileConfig, reconDate, sessionName);
                default -> throw new FilerException("Unsupported file extension: " + reconFileConfig.getFileExtension());
            }

            if (reconFiles.isEmpty()) {
                String resolvedFileName = resolveFileName(reconFileConfig.getFileName(), reconDate, sessionName);
                String dateStr = formatFileDate(reconDate, reconFileConfig.getFileDateFormat());
                log.warn("No reconciliation file found during preflight. Pattern: '{}', Resolved: '{}', Date: '{}', Extension: '{}'",
                        reconFileConfig.getFileName(), resolvedFileName, dateStr, reconFileConfig.getFileExtension());
                missingFiles.add(String.format("%s file missing: Recon file '%s' not found for date '%s'", sourceType, resolvedFileName, dateStr));
            }
        }

        return missingFiles;
    }

    /**
     * Prepare raw report exports before checking for the configured reconciliation filename.
     * Without this step, preflight reports the renamed file as missing before the normal
     * processing flow gets an opportunity to rename or move it from staging.
     */
    private void prepareRenamedFilesForPreflight(SourceLocation sourceLocation, File fileDir, String localPath) {
        if (!Boolean.TRUE.equals(sourceLocation.getRenameFilesEnabled())) {
            return;
        }

        String stagingPath = sourceLocation.getStagingPath();
        if (Boolean.TRUE.equals(sourceLocation.getPostRenameMoveEnabled())
                && stagingPath != null && !stagingPath.isBlank()) {
            File stagingDir = new File(stagingPath);
            if (stagingDir.exists() && stagingDir.isDirectory()) {
                log.info("[FileRename] Preflight rename+move for source location {}, staging: {}, destination: {}",
                        sourceLocation.getId(), stagingDir.getAbsolutePath(), localPath);
                fileRenameService.renameAndMoveReportFiles(stagingDir, localPath, true);
                return;
            }

            log.warn("[FileRename] Staging path does not exist or is not a directory during preflight: {}; falling back to in-place rename",
                    stagingPath);
        }

        log.info("[FileRename] Preflight in-place rename for source location {}, scanning: {}",
                sourceLocation.getId(), fileDir.getAbsolutePath());
        fileRenameService.renameReportFiles(fileDir);
    }


    public FileProcessingResult processReconciliationFileWithBalances(SourceType sourceType, Long glMaintenanceId, String reconDate, Long sessionId, ModuleType moduleType, boolean proceedOnFileMiss)
            throws FilerException, FileNotFoundException {
        List<String> missingFiles = new ArrayList<>();

        String sessionName = null;
        if (sessionId != null) {
            ModuleSession moduleSession = moduleSessionRepository.findById(sessionId)
                    .orElseThrow(() -> new ResourceNotFoundException("Module session not found"));
            sessionName = moduleSession.getSessionName();
            log.info("Using session: {} (ID: {})", sessionName, sessionId);
        }

        List<FileConfig> reconFileConfigs;

        if (sessionId != null) {
            reconFileConfigs = fileConfigRepository.findAllByGlMaintenanceIdAndSourceTypeAndSession_IdAndStatusOrderByIdAsc(glMaintenanceId, sourceType, sessionId, true);
            if (reconFileConfigs.isEmpty()) {
                throw new ResourceNotFoundException("No file configs found for session ID: " + sessionId);
            }
        } else {
            reconFileConfigs = fileConfigRepository.findAllByGlMaintenanceIdAndSourceTypeAndSessionIsNullAndStatus(glMaintenanceId, sourceType, true);
        }

        if (reconFileConfigs.isEmpty()) {
            throw new ResourceNotFoundException(sourceType + " file for selected date not available for processing");
        }

        FileProcessingResult combinedResult = FileProcessingResult.builder()
                .transactions(new ArrayList<>())
                .balances(null)
                .balancesList(new ArrayList<>())
                .build();

        for (FileConfig reconFileConfig : reconFileConfigs) {
            SourceLocation sourceLocation = sourceLocationRepository.findByReconFileConfigId(reconFileConfig.getId())
                    .orElseThrow(() -> new RuntimeException(sourceType + " file configuration not found"));

            String localPath = sourceLocation.getLocalPath();

            if (localPath.contains("{")) {
                localPath = resolvePath(localPath, reconDate, sessionName);
                log.info("Resolved path from '{}' to '{}'", sourceLocation.getLocalPath(), localPath);
            }

            if (Objects.equals(moduleType.getReconType(), ReconType.NOSTROS) && !sourceLocation.getLocalPath().contains("{")) {
                String dateStr = formatFileDate(reconDate, reconFileConfig.getFileDateFormat());
                localPath += dateStr;
                log.info("Legacy Nostro path encountered");
            }

            File fileDir = new File(localPath);
            if (!fileDir.isDirectory() || !fileDir.exists()) {
                throw new ResourceNotFoundException("Directory not found: " + fileDir.getAbsolutePath());
            }

            // Rename files if enabled on source location (before listing)
            if (Boolean.TRUE.equals(sourceLocation.getRenameFilesEnabled())) {
                Boolean moveEnabled = sourceLocation.getPostRenameMoveEnabled();
                String stagingPath = sourceLocation.getStagingPath();
                log.info("[FileRename] DEBUG sourceLocation ID={}: renameFilesEnabled={}, postRenameMoveEnabled={} (class={}), stagingPath='{}', localPath='{}'", 
                        sourceLocation.getId(),
                        sourceLocation.getRenameFilesEnabled(), 
                        moveEnabled,
                        moveEnabled != null ? moveEnabled.getClass().getSimpleName() : "null",
                        stagingPath,
                        sourceLocation.getLocalPath());
                
                if (Boolean.TRUE.equals(moveEnabled) && stagingPath != null && !stagingPath.isBlank()) {
                    // Use staging path for rename+move workflow
                    File stagingDir = new File(sourceLocation.getStagingPath());
                    if (stagingDir.exists() && stagingDir.isDirectory()) {
                        log.info("[FileRename] Rename+Move enabled for source location {}, staging: {}, destination: {}", 
                                sourceLocation.getId(), stagingDir.getAbsolutePath(), localPath);
                        fileRenameService.renameAndMoveReportFiles(stagingDir, localPath, true);
                    } else {
                        log.warn("[FileRename] Staging path does not exist or is not a directory: {}, falling back to in-place rename", sourceLocation.getStagingPath());
                        fileRenameService.renameReportFiles(fileDir);
                    }
                } else {
                    // In-place rename only
                    log.info("[FileRename] Rename enabled (no move) for source location {}, scanning: {}", sourceLocation.getId(), fileDir.getAbsolutePath());
                    fileRenameService.renameReportFiles(fileDir);
                }
            }

            log.info("Processing recon files in local path: {}", localPath);

            List<File> reconFiles;

            switch (reconFileConfig.getFileExtension().toLowerCase()) {
                case ".txt", ".csv", ".xml", ".xls", ".xlsx" -> {
                    reconFiles = listMatchingFiles(fileDir, reconFileConfig, reconDate, sessionName);
                }
                default -> throw new FilerException("Unsupported file extension: " + reconFileConfig.getFileExtension());
            }

            if (reconFiles.isEmpty()) {
                String resolvedFileName = resolveFileName(reconFileConfig.getFileName(), reconDate, sessionName);
                String dateStr = formatFileDate(reconDate, reconFileConfig.getFileDateFormat());
                log.warn("No reconciliation file found. Pattern: '{}', Resolved: '{}', Date: '{}', Extension: '{}'",
                        reconFileConfig.getFileName(), resolvedFileName, dateStr, reconFileConfig.getFileExtension());

                if (proceedOnFileMiss) {
                    log.warn("proceedOnFileMiss=true, skipping missing file '{}' and continuing", resolvedFileName);
                    continue;
                }

                missingFiles.add(String.format("Recon file '%s' not found for date '%s'", resolvedFileName, dateStr));
                continue;
            }

            log.info("Processing file with balance extraction for config ID: {}", reconFileConfig.getId());
            FileProcessingResult result = globalFileReader.readTransactionsFileWithBalances(
                    glMaintenanceId,
                    "Reconciliation",
                    reconFiles,
                    "Process",
                    GFRProductConfigRequest.builder()
                            .fileConfigId(reconFileConfig.getId())
                            .sourceType(sourceType)
                            .build(),
                    reconDate);

            result.getTransactions().forEach(txn -> txn.setFileType(reconFileConfig.getFileType().name()));
            log.info("Total transactions set [{}]", result.getTransactions().size());
            combinedResult.getTransactions().addAll(result.getTransactions());

            // Handle multi-balance mode: propagate the list of balances from the file result
            if (result.getBalancesList() != null && !result.getBalancesList().isEmpty()) {
                String balanceTag = !reconFiles.isEmpty() ? reconFiles.get(0).getName() : resolveFileName(reconFileConfig.getFileName(), reconDate, sessionName);
                for (Balances multiEntry : result.getBalancesList()) {
                    multiEntry.setFileType(reconFileConfig.getFileType().name());
                    multiEntry.setTag(balanceTag);
                }
                combinedResult.getBalancesList().addAll(result.getBalancesList());
                log.info("Multi-balance extraction: {} entries added from file config {}",
                        result.getBalancesList().size(), reconFileConfig.getId());
            }

            // Handle single-balance mode
            if (result.getBalances() != null) {
                String balanceTag = !reconFiles.isEmpty() ? reconFiles.get(0).getName() : resolveFileName(reconFileConfig.getFileName(), reconDate, sessionName);
                result.getBalances().setFileType(reconFileConfig.getFileType().name());
                result.getBalances().setTag(balanceTag);
                combinedResult.getBalancesList().add(result.getBalances());

                if (shouldReplaceCombinedBalance(combinedResult.getBalances(), result.getBalances())) {
                    combinedResult.setBalances(result.getBalances());
                    log.info("Selected {} balance file type for {} balances", reconFileConfig.getFileType(), sourceType);
                }
                log.info("Extracted balances - Opening: {}, Closing: {}, tag: {}, type: {}",
                        result.getBalances().getOpeningBalance(),
                        result.getBalances().getClosingBalance(),
                        result.getBalances().getTag(),
                        result.getBalances().getFileType());
            }
        }


        if (!missingFiles.isEmpty()) {
            throw new FileNotFoundException(String.join("\n", missingFiles));
        }

        return combinedResult;
    }

    private boolean shouldReplaceCombinedBalance(Balances currentBalances, Balances candidateBalances) {
        if (candidateBalances == null) {
            return false;
        }
        if (currentBalances == null) {
            return true;
        }
        boolean currentIsFloat = isFileType(currentBalances.getFileType(), FileType.FLOAT);
        boolean candidateIsFloat = isFileType(candidateBalances.getFileType(), FileType.FLOAT);

        // Prefer non-float balances when both exist for the same side.
        if (currentIsFloat && !candidateIsFloat) {
            return true;
        }
        if (!currentIsFloat && candidateIsFloat) {
            return false;
        }

        // Otherwise keep the first extracted balance.
        return false;
    }

    private boolean isFileType(String fileType, FileType expected) {
        return fileType != null && expected.name().equalsIgnoreCase(fileType);
    }

    public Pair<ReconTypeFileInfo, List<TransactionRecord>> checkReconciliationFile(
            String reconDate, GFRProductConfigRequest previewRequest, Optional<ReconType> optionalReconType)
            throws FilerException, FileNotFoundException {

        // Fetch session name if sessionId is provided
        String sessionName = null;
        if (previewRequest.getSessionId() != null) {
            ModuleSession moduleSession = moduleSessionRepository.findById(previewRequest.getSessionId())
                    .orElseThrow(() -> new ResourceNotFoundException("Module session not found"));
            sessionName = moduleSession.getSessionName();
            log.info("Using session: {} (ID: {})", sessionName, previewRequest.getSessionId());
        }

        log.info("***** File config id {}, gl maintenance id {}, sourceType {}", previewRequest.getFileConfigId(), previewRequest.getGlMaintenanceId(), previewRequest.getSourceType());

        FileConfig reconFileConfig = fileConfigRepository.findByFileConfigIdAndGlMaintenanceIdAndFileType(
                previewRequest.getFileConfigId(), previewRequest.getGlMaintenanceId(), previewRequest.getSourceType())
                .orElseThrow(() -> new RuntimeException(
                        "No FileConfig found for fileConfigId=" + previewRequest.getFileConfigId()
                                + ", glMaintenanceId=" + previewRequest.getGlMaintenanceId()
                                + ", sourceType=" + previewRequest.getSourceType()
                                + ". File for selected date not available for processing."));

        SourceLocation sourceLocation = sourceLocationRepository.findByReconFileConfigId(reconFileConfig.getId())
                .orElseThrow(() -> new RuntimeException(
                        "No SourceLocation configured for fileConfigId=" + previewRequest.getFileConfigId()
                                + " (sourceType=" + previewRequest.getSourceType() + ")."));

        String localPath = sourceLocation.getLocalPath();

        // Resolve path with placeholders if they exist (handles null sessionName gracefully)
        if (localPath.contains("{")) {
            localPath = resolvePath(localPath, reconDate, sessionName);
            log.info("Resolved path from '{}' to '{}'", sourceLocation.getLocalPath(), localPath);
        }

        // Legacy NOSTROS path handling (backward compatibility) - only if no placeholders were used
        if (optionalReconType.isPresent() && Objects.equals(optionalReconType.get(), ReconType.NOSTROS) && !sourceLocation.getLocalPath().contains("{")) {
            String dateStr = formatFileDate(reconDate, reconFileConfig.getFileDateFormat());
            localPath += dateStr;
            log.info("Legacy Nostro path encountered");
        }

        File fileDir = new File(localPath);

        if (!fileDir.isDirectory() || !fileDir.exists()) {
            throw new RuntimeException("Directory not found: " + fileDir.getAbsolutePath());
        }

        // Rename files if enabled on source location (before listing)
        if (Boolean.TRUE.equals(sourceLocation.getRenameFilesEnabled())) {
            Boolean moveEnabled = sourceLocation.getPostRenameMoveEnabled();
            String stagingPath = sourceLocation.getStagingPath();
            log.info("[FileRename] DEBUG sourceLocation ID={}: renameFilesEnabled={}, postRenameMoveEnabled={} (class={}), stagingPath='{}', localPath='{}'", 
                    sourceLocation.getId(),
                    sourceLocation.getRenameFilesEnabled(), 
                    moveEnabled,
                    moveEnabled != null ? moveEnabled.getClass().getSimpleName() : "null",
                    stagingPath,
                    sourceLocation.getLocalPath());
            
            if (Boolean.TRUE.equals(moveEnabled) && stagingPath != null && !stagingPath.isBlank()) {
                // Use staging path for rename+move workflow
                File stagingDir = new File(sourceLocation.getStagingPath());
                if (stagingDir.exists() && stagingDir.isDirectory()) {
                    log.info("[FileRename] Rename+Move enabled for source location {}, staging: {}, destination: {}", 
                            sourceLocation.getId(), stagingDir.getAbsolutePath(), localPath);
                    fileRenameService.renameAndMoveReportFiles(stagingDir, localPath, true);
                } else {
                    log.warn("[FileRename] Staging path does not exist or is not a directory: {}, falling back to in-place rename", sourceLocation.getStagingPath());
                    fileRenameService.renameReportFiles(fileDir);
                }
            } else {
                // In-place rename only
                log.info("[FileRename] Rename enabled (no move) for source location {}, scanning: {}", sourceLocation.getId(), fileDir.getAbsolutePath());
                fileRenameService.renameReportFiles(fileDir);
            }
        }

        log.info("Checking directory: {}", fileDir.getAbsolutePath());

        List<File> reconFiles;

        switch (reconFileConfig.getFileExtension().toLowerCase()) {
            case ".txt", ".csv", ".xml", ".xls", ".xlsx"  -> {
                reconFiles = listMatchingFiles(fileDir, reconFileConfig, reconDate, sessionName);
            }
            default -> throw new FilerException(
                    "Unsupported file extension: " + reconFileConfig.getFileExtension());
        }

        if (reconFiles.isEmpty()) {
            // Resolve filename for better error message
            String resolvedFileName = resolveFileName(reconFileConfig.getFileName(), reconDate, sessionName);
            String dateStr = formatFileDate(reconDate, reconFileConfig.getFileDateFormat());
            log.warn("No reconciliation file found. Pattern: '{}', Resolved: '{}', Date: '{}', Extension: '{}'",
                    reconFileConfig.getFileName(), resolvedFileName, dateStr, reconFileConfig.getFileExtension());
            throw new FileNotFoundException(String.format("No reconciliation file found for filename: %s, date: %s, and extension: %s",
                    resolvedFileName, dateStr, reconFileConfig.getFileExtension()));
        }

        var transactions = globalFileReader.readTransactionsFile(
                previewRequest.getGlMaintenanceId(),
                previewRequest.getMgtType(),
                reconFiles,
                "Preview",
                previewRequest);

        return transactions;
    }

    public List<File> listMatchingFiles(File directory, FileConfig config, String reconDate, String sessionName) {
        if (directory == null || !directory.exists() || !directory.isDirectory()) {
            return Collections.emptyList();
        }

        String dateStr = formatFileDate(reconDate, config.getFileDateFormat());
        log.info("Recon date: {}", reconDate);
        log.info("Parsed Recon date: {}", dateStr);
        log.info("Session name: {}", sessionName);

        String fileNameBase = config.getFileName();
        String extension = config.getFileExtension();

        // Resolve filename if it contains placeholders like {SESSION}
        String resolvedFileName = resolveFileName(fileNameBase, reconDate, sessionName);
        log.info("Original filename pattern: {}", fileNameBase);
        log.info("Resolved filename pattern: {}", resolvedFileName);

        File[] files = directory.listFiles();
        if (files == null) {
            log.warn("Unable to list files in directory: {}", directory.getAbsolutePath());
            return Collections.emptyList();
        }

        boolean fileHasDate = config.getFileHasDate() != null ? config.getFileHasDate() : true;

        log.info("Found {} files in directory. Looking for: base='{}', date='{}' (check: {}), extension='{}'",
                files.length, resolvedFileName, dateStr, fileHasDate, extension);
        if (files.length > 0 && files.length <= 20) {
            for (File f : files) {
                if (f.isFile()) {
                    log.debug("  Available file: {}", f.getName());
                }
            }
        }

        String extensionLower = extension.toLowerCase();

        return Arrays.stream(files)
                .filter(File::isFile)
                .filter(file -> {
                    String fileName = file.getName();
                    String fileNameLower = fileName.toLowerCase();

                    // Check: contains filename base (case-sensitive), and ends with correct extension (case-insensitive)
                    boolean matchesBase = fileName.contains(resolvedFileName);
                    boolean matchesExtension = fileNameLower.endsWith(extensionLower);

                    boolean matchesDate = !fileHasDate || fileNameLower.contains(dateStr.toLowerCase());

                    boolean matches = matchesBase && matchesDate && matchesExtension;

                    if (!matches && log.isDebugEnabled()) {
//                        log.debug("  File '{}' rejected: base={}, date={} (required: {}), ext={}",
//                                fileName, matchesBase, matchesDate, fileHasDate, matchesExtension);
                    }

                    return matches;
                })
                .collect(Collectors.toList());
    }

    public String formatFileDate(String dateStr, String dateFormat) {
        try {
            SimpleDateFormat inputFormat = new SimpleDateFormat("yyyy-MM-dd");
            SimpleDateFormat outputFormat = new SimpleDateFormat(dateFormat, Locale.ENGLISH);

            Date date = inputFormat.parse(dateStr);
            String formattedDate = outputFormat.format(date);

            formattedDate = applyCasingFromPattern(formattedDate, dateFormat);

            return formattedDate;

        } catch (ParseException e) {
            throw new FileDateFormatException("Error parsing date: " + dateStr + " with format yyyy-MM-dd" + e.getMessage());
        }
    }

    /**
     * Resolves filename placeholders like {SESSION}, {year:yyyy}, {month:MMM}, {date:yyyyMMdd}, etc.
     * eg "0001100104442_54_{SESSION}_" with session="0830" → "0001100104442_54_0830_"
     * eg "FILE_{date:yyyyMMdd}_{SESSION}" with date="2025-03-02", session="0830" → "FILE_20250302_0830"
     */
    public String resolveFileName(String fileNamePattern, String reconDate, String sessionName) {
        if (fileNamePattern == null || !fileNamePattern.contains("{")) {

            return fileNamePattern; // No placeholders
        }

        Date date;
        try {
            SimpleDateFormat inputFormat = new SimpleDateFormat("yyyy-MM-dd");
            date = inputFormat.parse(reconDate);
        } catch (ParseException e) {
            throw new FileDateFormatException("Error parsing date: " + reconDate);
        }

        Pattern placeholderPattern = Pattern.compile("\\{([^}]+)\\}");
        Matcher matcher = placeholderPattern.matcher(fileNamePattern);
        StringBuffer sb = new StringBuffer();

        while (matcher.find()) {
            String content = matcher.group(1);
            String replacement = resolvePlaceholder(content, date, sessionName);
            matcher.appendReplacement(sb, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(sb);


        return sb.toString();
    }
//    public String resolveFileName(String fileNamePattern, String reconDate, String sessionName) {
//        if (fileNamePattern == null || !fileNamePattern.contains("{")) {
//            log.warn("resolved file Name  :::::::::::::: {}",fileNamePattern);
//            log.warn("ReconDate :::::{}",reconDate);
//
//            return fileNamePattern; // No placeholders
//        }
//
//        String resolved = fileNamePattern;
//        if (resolved.contains("{Date:")) {
//            resolved = resolveDate(resolved, reconDate);
//        }
//        if (sessionName != null && !sessionName.isEmpty()) {
//            resolved = resolved.replace("{SESSION}", sessionName);
//        } else {
//            resolved = resolved.replace("{SESSION}", "");
//        }
//        log.warn("resolved file Name  :::::::::::::: {}",resolved);
//        return resolved;
//    }
    /**
     * Resolves path placeholders like {year:yyyy}, {month:MMM}, {date:yyyyMMdd}, {date:yyyyMMdd:SESSION}, {SESSION}.
     * eg:
     * - "/path/{year:yyyy}/{month:MMM}/" with date="2025-03-02" → "/path/2025/MAR/"
     * - "/path/{date:yyyyMMdd:_SESSION}/" with date="2025-03-02", session="0830" → "/path/20250302_0830/"
     * - "/path/{SESSION}/" with session="0830" → "/path/0830/"
     */
    public String resolvePath(String path, String reconDate, String sessionName) {
        if (path == null || !path.contains("{")) {
            return path; // No placeholders
        }

        String resolved = path;

        Date date;
        try {
            SimpleDateFormat inputFormat = new SimpleDateFormat("yyyy-MM-dd");
            date = inputFormat.parse(reconDate);
        } catch (ParseException e) {
            throw new FileDateFormatException("Error parsing date: " + reconDate);
        }

        Pattern placeholderPattern = Pattern.compile("\\{([^}]+)\\}");
        Matcher matcher = placeholderPattern.matcher(path);
        StringBuffer sb = new StringBuffer();

        while (matcher.find()) {
            String content = matcher.group(1); // Content inside {}
            String replacement = resolvePlaceholder(content, date, sessionName);
            matcher.appendReplacement(sb, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(sb);

        return sb.toString();
    }

    /**
     * Resolves a single placeholder.
     * Format: {SESSION} or {type:format} or {type:format:sessionPrefix}
     * - {SESSION} → sessionName
     * - {year:yyyy} → "2025"
     * - {month:MMM} → "MAY" (uppercase)
     * - {month:Mmm} → "May" (capitalized)
     * - {month:mmm} → "may" (lowercase)
     * - {date:yyyyMMdd} → "20250302"
     * - {date:yyyyMMdd:SESSION} → "20250302" + sessionName
     * - {date:yyyyMMdd:_SESSION} → "20250302_" + sessionName
     */
    private String resolvePlaceholder(String content, Date date, String sessionName) {
        if ("SESSION".equals(content)) {
            return sessionName != null ? sessionName : "";
        }

        String[] parts = content.split(":", 3);
        String type = parts[0];

        if (parts.length < 2) {
            throw new IllegalArgumentException("Invalid placeholder format: {" + content + "}");
        }

        String format = parts[1];
        SimpleDateFormat formatter = new SimpleDateFormat(format, Locale.ENGLISH);
        String formattedDate = formatter.format(date);

        formattedDate = applyCasingFromPattern(formattedDate, format);

        if (parts.length > 2 && sessionName != null && !sessionName.isEmpty()) {
            String sessionPart = parts[2].replace("SESSION", sessionName);
            formattedDate += sessionPart;
        }

        return formattedDate;
    }

    /**
     * Applies casing transformation to match the pattern's casing for month names.
     * Examples:
     * - Pattern "MMM" (all uppercase) → output "MAY"
     * - Pattern "Mmm" (capitalized) → output "May"
     * - Pattern "mmm" (all lowercase) → output "may"
     * - Pattern "MMMM" → output "MARCH"
     * - Pattern "Mmmm" → output "March"
     */
    private String applyCasingFromPattern(String formattedDate, String pattern) {
        // Check if pattern contains month names (MMM or MMMM)
        boolean hasShortMonth = pattern.contains("MMM") && !pattern.contains("MMMM");
        boolean hasLongMonth = pattern.contains("MMMM");

        if (!hasShortMonth && !hasLongMonth) {
            return formattedDate;
        }

        String monthPattern = hasLongMonth ? extractPattern(pattern, 'M', 'M') : extractPattern(pattern, 'M', 'M');

        if (monthPattern == null || monthPattern.isEmpty()) {
            return formattedDate;
        }

        CasingStyle casing = determineCasing(monthPattern);

        return applyMonthCasing(formattedDate, casing);
    }

    /**
     * Extracts a pattern segment (e.g., "MMM" or "MMMM" from "dd-MMM-yyyy")
     */
    private String extractPattern(String pattern, char... patternChars) {
        for (char pc : patternChars) {
            int start = pattern.indexOf(pc);
            if (start >= 0) {
                int end = start;
                while (end < pattern.length() && (pattern.charAt(end) == pc || pattern.charAt(end) == Character.toLowerCase(pc))) {
                    end++;
                }
                return pattern.substring(start, end);
            }
        }
        return null;
    }

    private CasingStyle determineCasing(String patternPart) {
        if (patternPart == null || patternPart.isEmpty()) {
            return CasingStyle.ORIGINAL;
        }

        boolean allUpper = patternPart.equals(patternPart.toUpperCase());
        boolean allLower = patternPart.equals(patternPart.toLowerCase());
        boolean capitalized = Character.isUpperCase(patternPart.charAt(0)) &&
                             patternPart.substring(1).equals(patternPart.substring(1).toLowerCase());

        if (allUpper) return CasingStyle.UPPERCASE;
        if (allLower) return CasingStyle.LOWERCASE;
        if (capitalized) return CasingStyle.CAPITALIZE;

        return CasingStyle.ORIGINAL;
    }

    private String applyMonthCasing(String formattedDate, CasingStyle casing) {
        return switch (casing) {
            case UPPERCASE -> formattedDate.toUpperCase();
            case LOWERCASE -> formattedDate.toLowerCase();
            case CAPITALIZE -> capitalizeWords(formattedDate);
            default -> formattedDate;
        };
    }

    private String capitalizeWords(String text) {
        if (text == null || text.isEmpty()) {
            return text;
        }
         return text.substring(0, 1).toUpperCase() + text.substring(1).toLowerCase();
    }

    private enum CasingStyle {
        UPPERCASE,
        LOWERCASE,
        CAPITALIZE,
        ORIGINAL
    }

    private String resolveDate(String pattern, String reconDate) {

        if (reconDate == null || reconDate.isEmpty()) {
            return pattern;
        }

        // extract format between {Date:...}
        Pattern p = Pattern.compile("\\{Date:(.+?)\\}");
        Matcher m = p.matcher(pattern);

        String result = pattern;

        while (m.find()) {
            String format = m.group(1);

            LocalDate date = LocalDate.parse(reconDate);
            DateTimeFormatter formatter = DateTimeFormatter.ofPattern(format);

            result = result.replace(m.group(0), date.format(formatter));
        }

        return result;
    }

}
