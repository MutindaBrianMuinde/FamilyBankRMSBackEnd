package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.components;

import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.repository.FileConfigRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.SourceLocation;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Repository.SourceLocationRepository;
import co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileConfig.ReconFileRepository;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig.ReconTypeFileInfo;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.GlobalFileReader;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.TransactionRecord;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions.FileDateFormatException;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.GFRProductConfigRequest;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.utils.GlobalFileReaderUtilities;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.util.Pair;
import org.springframework.stereotype.Service;

import javax.annotation.processing.FilerException;
import java.io.File;
import java.io.FileNotFoundException;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.*;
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

    /**
     * Process reconciliation file using database configuration (for internal/scheduled processing)
     * 
     * @param sourceType The source type (e.g., "CORE", "MPESA", etc.)
     * @param glMaintenanceId GL maintenance identifier
     * @param reconDate Reconciliation date in yyyy-MM-dd format
     * @return Pair of file configuration and transaction records
     */
    public List<TransactionRecord> processReconciliationFile(
            SourceType sourceType, Long glMaintenanceId, String reconDate) throws FilerException, FileNotFoundException {

        List<TransactionRecord> transactionRecords = new ArrayList<>();

        List<FileConfig> reconFileConfigs = fileConfigRepository.findAllByGlMaintenanceIdAndFileType(glMaintenanceId, sourceType);

        if (reconFileConfigs.isEmpty()) {
            throw new ResourceNotFoundException(sourceType + " file for selected date not available for processing");
        }

        for (FileConfig reconFileConfig : reconFileConfigs) {
            SourceLocation sourceLocation = sourceLocationRepository.findByReconFileConfigId(reconFileConfig.getId())
                    .orElseThrow(() -> new RuntimeException(
                            sourceType + " file configuration not found"));

            File fileDir = new File(sourceLocation.getLocalPath());
            if (!fileDir.isDirectory() || !fileDir.exists()) {
                throw new RuntimeException("Directory not found: " + fileDir.getAbsolutePath());
            }

            List<File> reconFiles;

            switch (reconFileConfig.getFileExtension().toLowerCase()) {
                case ".txt", ".csv", ".xml", ".xls", ".xlsx" -> {
                    reconFiles = listMatchingFiles(fileDir, reconFileConfig, reconDate);
                }
                default -> throw new FilerException(
                        "Unsupported file extension: " + reconFileConfig.getFileExtension());
            }

            if (reconFiles.isEmpty()) {
                log.warn("No reconciliation file found for prefix '{}', date '{}', and extension '{}'",
                        reconFileConfig.getFileName(), reconDate, reconFileConfig.getFileExtension());
                throw new FileNotFoundException(String.format("No reconciliation file found for prefix %s, date %s, and extension %s",
                        reconFileConfig.getFileName(), reconDate, reconFileConfig.getFileExtension()));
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
     * Check reconciliation file using preview request (for UI preview)
     * 
     * @param reconDate Reconciliation date in yyyy-MM-dd format
     * @param previewRequest Preview request with configuration
     * @return Pair of file configuration and transaction records
     */
    public Pair<ReconTypeFileInfo, List<TransactionRecord>> checkReconciliationFile(
            String reconDate, GFRProductConfigRequest previewRequest) throws FilerException, FileNotFoundException {

        FileConfig reconFileConfig = fileConfigRepository.findByGlMaintenanceIdAndFileType(previewRequest.getGlMaintenanceId(), previewRequest.getSourceType())
                .orElseThrow(() -> new RuntimeException(
                        previewRequest.getFileType() + " file for selected date not available for processing"));

        SourceLocation sourceLocation = sourceLocationRepository.findByReconFileConfigId(reconFileConfig.getId())
                .orElseThrow(() -> new RuntimeException(
                        previewRequest.getFileType() + " file for selected date not available for processing"));

        File fileDir = new File(sourceLocation.getLocalPath());
        if (!fileDir.isDirectory() || !fileDir.exists()) {
            throw new RuntimeException("Directory not found: " + fileDir.getAbsolutePath());
        }
        log.info("Checking directory: {}", fileDir.getAbsolutePath());

        List<File> reconFiles;

        switch (reconFileConfig.getFileExtension().toLowerCase()) {
            case ".txt", ".csv", ".xml", ".xls", ".xlsx"  -> {
                reconFiles = listMatchingFiles(fileDir, reconFileConfig, reconDate);
            }
            default -> throw new FilerException(
                    "Unsupported file extension: " + reconFileConfig.getFileExtension());
        }

        if (reconFiles.isEmpty()) {
            log.warn("No reconciliation file found for prefix '{}', date '{}', and extension '{}'",
                    reconFileConfig.getFileName(), reconDate, reconFileConfig.getFileExtension());
            throw new FileNotFoundException(String.format("No reconciliation file found for prefix %s, date %s, and extension %s", reconFileConfig.getFileName(), reconDate, reconFileConfig.getFileExtension()));
        }

        var transactions = globalFileReader.readTransactionsFile(
                previewRequest.getGlMaintenanceId(),
                previewRequest.getMgtType(),
                reconFiles,
                "Preview",
                previewRequest);
         return transactions;
    }

    public List<File> listMatchingFiles(File directory, FileConfig config, String reconDate) {
        if (directory == null || !directory.exists() || !directory.isDirectory()) {
            return Collections.emptyList();
        }

        String dateStr = formatFileDate(reconDate, config.getFileDateFormat());  // e.g., "20250513"
        log.info("Recon date: {}", reconDate);
        log.info("Parsed Recon date: {}", dateStr);
        String fileNameBase = config.getFileName();   // Should be "0543000104350_54_"
        String prefix = fileNameBase + dateStr;       // Should become "0543000104350_54_20250513"
        String extension = config.getFileExtension(); // ".txt"

//        String regex = "^" + Pattern.quote(prefix) + ".*" + Pattern.quote(extension) + "$";
        String regex = "^" + Pattern.quote(prefix) + ".*";
        Pattern pattern = Pattern.compile(regex, Pattern.CASE_INSENSITIVE);

        return Arrays.stream(Objects.requireNonNull(directory.listFiles()))
                .filter(File::isFile)
                .filter(file -> {
                    return file.getName().contains(prefix);
                })
                .filter(f -> {
                    boolean matches = pattern.matcher(f.getName()).matches();
                    return matches;
                })
                .collect(Collectors.toList());
    }

    private String formatFileDate(String dateStr, String dateFormat) {
        try {

            // Use yyyy (calendar year), NOT YYYY (week year)
            SimpleDateFormat inputFormat = new SimpleDateFormat("yyyy-MM-dd");
            SimpleDateFormat outputFormat = new SimpleDateFormat(dateFormat);

            Date date = inputFormat.parse(dateStr);

            return outputFormat.format(date);

        } catch (ParseException e) {
            throw new FileDateFormatException("Error parsing date: " + dateStr + " with format yyyy-MM-dd" + e.getMessage());
        }
    }

}
