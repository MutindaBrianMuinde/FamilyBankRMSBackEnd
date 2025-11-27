package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.components;

 import co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileConfig.ReconFileConfig;
import co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileConfig.ReconFileRepository;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig.ReconTypeFileInfo;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.GlobalFileReader;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.TransactionRecord;
 import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions.FileDateFormatException;
 import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.GFRProductConfigRequest;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.utils.GlobalFileReaderUtilities;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.util.Pair;
import org.springframework.stereotype.Service;

 import javax.annotation.processing.FilerException;
 import java.io.File;
 import java.io.FileNotFoundException;
 import java.io.IOException;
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


    public Pair<ReconTypeFileInfo, List<TransactionRecord>> checkReconciliationFile(
            String reconDate, GFRProductConfigRequest previewRequest) throws FilerException, FileNotFoundException {

        ReconFileConfig reconFileConfig = reconFileRepository
                .findByReconTypeAndFileType(previewRequest.getReconType(), previewRequest.getFileType())
                .orElseThrow(() -> new RuntimeException(
                        previewRequest.getFileType() + " file for selected date not available for processing"));

        File fileDir = new File(reconFileConfig.getLocalFilePath());
        if (!fileDir.isDirectory() || !fileDir.exists()) {
            throw new RuntimeException("Directory not found: " + fileDir.getAbsolutePath());
        }

        List<File> reconFiles;

        switch (reconFileConfig.getFileExtension().toLowerCase()) {
            case ".txt", ".csv" -> {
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

        log.info("Found {} matching file(s): {}", reconFiles.size(),
                reconFiles.stream().map(File::getName).collect(Collectors.joining(", ")));

        var transactions = globalFileReader.readTransactionsFile(
                previewRequest.getReconType(),
                previewRequest.getFileType(),
                previewRequest.getMgtType(),
                reconFiles,
                "Preview",
                previewRequest);

        return transactions;
    }

    public List<File> listMatchingFiles(File directory, ReconFileConfig config, String reconDate) {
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

        log.info("Looking for file {}", prefix);

        return Arrays.stream(Objects.requireNonNull(directory.listFiles()))
                .filter(File::isFile)
                .filter(file -> {
                    log.info("file name {}, found {}", file.getName(), file.getName().contains(prefix));
                    return file.getName().contains(prefix);
                })
                .filter(f -> {
                    boolean matches = pattern.matcher(f.getName()).matches();
                    log.info("{}: {}", matches ? "MATCH  " : "IGNORED", f.getName());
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
