package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.components;

import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.repository.FileConfigRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleSession;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleSessionRepository;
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
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.util.Pair;
import org.springframework.stereotype.Service;

import javax.annotation.processing.FilerException;
import java.io.File;
import java.text.ParseException;
import java.text.SimpleDateFormat;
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
            log.info("Using session: {} (ID: {})", sessionName, sessionId);
        }

        List<TransactionRecord> transactionRecords = new ArrayList<>();

        List<FileConfig> reconFileConfigs = fileConfigRepository.findAllByGlMaintenanceIdAndFileType(glMaintenanceId, sourceType);

        if (reconFileConfigs.isEmpty()) {
            throw new ResourceNotFoundException(sourceType + " file for selected date not available for processing");
        }

        for (FileConfig reconFileConfig : reconFileConfigs) {
            SourceLocation sourceLocation = sourceLocationRepository.findByReconFileConfigId(reconFileConfig.getId())
                    .orElseThrow(() -> new RuntimeException(
                            sourceType + " file configuration not found"));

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
                throw new FileNotFoundException(String.format("No reconciliation file found for prefix %s, date %s, and extension %s",
                        resolvedFileName, dateStr, reconFileConfig.getFileExtension()));
            }

            // Load configuration from database and process with action "Process"
            var transactions = globalFileReader.readTransactionsFile(
                    glMaintenanceId,
                    "Reconciliation",
                    reconFiles,
                    "Process",
                    GFRProductConfigRequest.builder().fileConfigId(reconFileConfig.getId()).sourceType(sourceType).build());

            transactionRecords.addAll(transactions.getSecond());
        }

        return transactionRecords;
    }

    /**
     * Process reconciliation file and extract both transactions and balances.
     * This method loads configurations from the database (including balance configs) 
     * and processes files with balance extraction enabled.
     * 
     * @param sourceType Source type (SWITCH, CBS, etc.)
     * @param glMaintenanceId GL maintenance ID
     * @param reconDate Reconciliation date
     * @return FileProcessingResult containing transactions and extracted balances
     */
    public FileProcessingResult processReconciliationFileWithBalances(
            SourceType sourceType, Long glMaintenanceId, String reconDate, Long sessionId, ModuleType moduleType)
            throws FilerException, FileNotFoundException {

        // Fetch session name if sessionId is provided
        String sessionName = null;
        if (sessionId != null) {
            ModuleSession moduleSession = moduleSessionRepository.findById(sessionId)
                    .orElseThrow(() -> new ResourceNotFoundException("Module session not found"));
            sessionName = moduleSession.getSessionName();
            log.info("Using session: {} (ID: {})", sessionName, sessionId);
        }

        List<FileConfig> reconFileConfigs = fileConfigRepository.findAllByGlMaintenanceIdAndFileType(
                glMaintenanceId, sourceType);

        if (reconFileConfigs.isEmpty()) {
            throw new ResourceNotFoundException(
                    sourceType + " file for selected date not available for processing");
        }

        FileProcessingResult combinedResult = FileProcessingResult.builder()
                .transactions(new ArrayList<>())
                .balances(Balances.builder()
                        .openingBalance(0.0)
                        .closingBalance(0.0)
                        .build())
                .build();

        for (FileConfig reconFileConfig : reconFileConfigs) {
            SourceLocation sourceLocation = sourceLocationRepository.findByReconFileConfigId(
                    reconFileConfig.getId())
                    .orElseThrow(() -> new RuntimeException(
                            sourceType + " file configuration not found"));

            String localPath = sourceLocation.getLocalPath();
            
            // Resolve path with placeholders if they exist
            if (localPath.contains("{")) {
                localPath = resolvePath(localPath, reconDate, sessionName);
                log.info("Resolved path from '{}' to '{}'", sourceLocation.getLocalPath(), localPath);
            }
            
            // Legacy NOSTROS path handling (backward compatibility) - only if no placeholders were used
            if (Objects.equals(moduleType.getReconType(), ModuleType.ReconType.NOSTROS) && !sourceLocation.getLocalPath().contains("{")) {
                String dateStr = formatFileDate(reconDate, reconFileConfig.getFileDateFormat());
                localPath += dateStr;
            }

            File fileDir = new File(localPath);
            if (!fileDir.isDirectory() || !fileDir.exists()) {
                throw new RuntimeException("Directory not found: " + fileDir.getAbsolutePath());
            }

            log.info("Processing recon files in local path: {}", localPath);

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
                throw new FileNotFoundException(String.format(
                        "No reconciliation file found for prefix %s, date %s, and extension %s",
                        resolvedFileName, dateStr, reconFileConfig.getFileExtension()));
            }

            // Load configuration from database and process with balance extraction
            log.info("Processing file with balance extraction for config ID: {}", reconFileConfig.getId());
            FileProcessingResult result = globalFileReader.readTransactionsFileWithBalances(
                    glMaintenanceId,
                    "Reconciliation",
                    reconFiles,
                    "Process",
                    GFRProductConfigRequest.builder()
                            .fileConfigId(reconFileConfig.getId())
                            .sourceType(sourceType)
                            .build());

            // Add transactions to combined result
            combinedResult.getTransactions().addAll(result.getTransactions());

            // Use the last file's balances (or you could implement aggregation logic)
            if (result.getBalances() != null) {
                combinedResult.setBalances(result.getBalances());
                log.info("Extracted balances - Opening: {}, Closing: {}",  result.getBalances().getOpeningBalance(),  result.getBalances().getClosingBalance());
            }
        }

        return combinedResult;
    }

    public Pair<ReconTypeFileInfo, List<TransactionRecord>> checkReconciliationFile(
            String reconDate, GFRProductConfigRequest previewRequest) throws FilerException, FileNotFoundException {

        // Fetch session name if sessionId is provided
        String sessionName = null;
        if (previewRequest.getSessionId() != null) {
            ModuleSession moduleSession = moduleSessionRepository.findById(previewRequest.getSessionId())
                    .orElseThrow(() -> new ResourceNotFoundException("Module session not found"));
            sessionName = moduleSession.getSessionName();
            log.info("Using session: {} (ID: {})", sessionName, previewRequest.getSessionId());
        }

        FileConfig reconFileConfig = fileConfigRepository.findByFileConfigIdAndGlMaintenanceIdAndFileType(
                previewRequest.getFileConfigId(), previewRequest.getGlMaintenanceId(), previewRequest.getSourceType())
                .orElseThrow(() -> new RuntimeException(
                        previewRequest.getFileType() + " file for selected date not available for processing"));

        SourceLocation sourceLocation = sourceLocationRepository.findByReconFileConfigId(reconFileConfig.getId())
                .orElseThrow(() -> new RuntimeException(
                        previewRequest.getFileType() + " file for selected date not available for processing"));

        String localPath = sourceLocation.getLocalPath();
        
        // Resolve path with placeholders if they exist (handles null sessionName gracefully)
        if (localPath.contains("{")) {
            localPath = resolvePath(localPath, reconDate, sessionName);
            log.info("Resolved path from '{}' to '{}'", sourceLocation.getLocalPath(), localPath);
        }
        
        File fileDir = new File(localPath + "/");
        if (!fileDir.isDirectory() || !fileDir.exists()) {
            throw new RuntimeException("Directory not found: " + fileDir.getAbsolutePath());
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

        String dateStr = formatFileDate(reconDate, config.getFileDateFormat());  // e.g., "20250513"
        log.info("Recon date: {}", reconDate);
        log.info("Parsed Recon date: {}", dateStr);
        log.info("Session name: {}", sessionName);
        
        String fileNameBase = config.getFileName();   // e.g., "0543000104350_54_" or "0543000104350_54_{SESSION}_"
        String extension = config.getFileExtension(); // e.g., ".txt"
        
        // Resolve filename if it contains placeholders like {SESSION}
        String resolvedFileName = resolveFileName(fileNameBase, reconDate, sessionName);
        log.info("Original filename pattern: {}", fileNameBase);
        log.info("Resolved filename pattern: {}", resolvedFileName);

        File[] files = directory.listFiles();
        if (files == null) {
            log.warn("Unable to list files in directory: {}", directory.getAbsolutePath());
            return Collections.emptyList();
        }

        // Log available files for debugging
        log.info("Found {} files in directory. Looking for: base='{}', date='{}', extension='{}'", 
                files.length, resolvedFileName, dateStr, extension);
        if (files.length > 0 && files.length <= 20) {
            for (File f : files) {
                if (f.isFile()) {
                    log.debug("  Available file: {}", f.getName());
                }
            }
        }

        // Only extension is case-insensitive; filename and date are case-sensitive
        String extensionLower = extension.toLowerCase();

        return Arrays.stream(files)
                .filter(File::isFile)
                .filter(file -> {
                    String fileName = file.getName();
                    String fileNameLower = fileName.toLowerCase();
                    
                    // Check: contains filename base (case-sensitive), contains date (case-INsensitive for month names), 
                    // and ends with correct extension (case-insensitive)
                    boolean matchesBase = fileName.contains(resolvedFileName);
                    boolean matchesDate = fileNameLower.contains(dateStr.toLowerCase());
                    boolean matchesExtension = fileNameLower.endsWith(extensionLower);
                    
                    boolean matches = matchesBase && matchesDate && matchesExtension;
                    
                    // Log why file doesn't match (only for first few files to avoid spam)
                    if (!matches && log.isDebugEnabled()) {
                        log.debug("  File '{}' rejected: base={}, date={}, ext={}", 
                                fileName, matchesBase, matchesDate, matchesExtension);
                    }
                    
                    return matches;
                })
                .collect(Collectors.toList());
    }

    private String formatFileDate(String dateStr, String dateFormat) {
        try {
            SimpleDateFormat inputFormat = new SimpleDateFormat("yyyy-MM-dd");
            SimpleDateFormat outputFormat = new SimpleDateFormat(dateFormat);

            Date date = inputFormat.parse(dateStr);

            return outputFormat.format(date);

        } catch (ParseException e) {
            throw new FileDateFormatException("Error parsing date: " + dateStr + " with format yyyy-MM-dd" + e.getMessage());
        }
    }

    /**
     * Resolves filename placeholders like {SESSION}.
     * Example: "0001100104442_54_{SESSION}_" with session="0830" → "0001100104442_54_0830_"
     */
    private String resolveFileName(String fileNamePattern, String reconDate, String sessionName) {
        if (fileNamePattern == null || !fileNamePattern.contains("{")) {
            return fileNamePattern; // No placeholders
        }
        
        String resolved = fileNamePattern;
        
        // Replace {SESSION} placeholder
        if (sessionName != null && !sessionName.isEmpty()) {
            resolved = resolved.replace("{SESSION}", sessionName);
        } else {
            // If no session provided, remove {SESSION} placeholder
            resolved = resolved.replace("{SESSION}", "");
        }
        
        return resolved;
    }

    /**
     * Resolves path placeholders like {year:yyyy}, {month:MMM}, {date:yyyyMMdd}, {date:yyyyMMdd:SESSION}, {SESSION}.
     * Examples:
     * - "/path/{year:yyyy}/{month:MMM}/" with date="2025-03-02" → "/path/2025/MAR/"
     * - "/path/{date:yyyyMMdd:_SESSION}/" with date="2025-03-02", session="0830" → "/path/20250302_0830/"
     * - "/path/{SESSION}/" with session="0830" → "/path/0830/"
     */
    private String resolvePath(String path, String reconDate, String sessionName) {
        if (path == null || !path.contains("{")) {
            return path; // No placeholders
        }
        
        String resolved = path;
        
        // Parse reconDate
        Date date;
        try {
            SimpleDateFormat inputFormat = new SimpleDateFormat("yyyy-MM-dd");
            date = inputFormat.parse(reconDate);
        } catch (ParseException e) {
            throw new FileDateFormatException("Error parsing date: " + reconDate);
        }
        
        // Find and replace all placeholders using regex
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
     * - {month:MMM} → "MAR"
     * - {date:yyyyMMdd} → "20250302"
     * - {date:yyyyMMdd:SESSION} → "20250302" + sessionName
     * - {date:yyyyMMdd:_SESSION} → "20250302_" + sessionName
     */
    private String resolvePlaceholder(String content, Date date, String sessionName) {
        if ("SESSION".equals(content)) {
            return sessionName != null ? sessionName : "";
        }
        
        String[] parts = content.split(":", 3); // Split into max 3 parts
        String type = parts[0]; // year, month, date
        
        if (parts.length < 2) {
            throw new IllegalArgumentException("Invalid placeholder format: {" + content + "}");
        }
        
        String format = parts[1];
        SimpleDateFormat formatter = new SimpleDateFormat(format);
        String formattedDate = formatter.format(date);
        
        // Check for third part (session suffix/prefix)
        if (parts.length > 2 && sessionName != null && !sessionName.isEmpty()) {
            String sessionPart = parts[2].replace("SESSION", sessionName);
            formattedDate += sessionPart;
        }
        
        return formattedDate;
    }

}
