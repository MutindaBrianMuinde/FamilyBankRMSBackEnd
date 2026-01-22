package co.ke.emtechhousee.emtr.Utils.GlobalFileReader;

import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.repository.FileConfigRepository;
import co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileConfig.ReconFileRepository;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig.ReconTypeConfigProcessor;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig.ReconTypeFileInfo;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.FileReadResult;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.TransactionRecord;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions.FileNotFoundException;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions.FileReaderException;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.GFRProductConfigRequest;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.utils.GlobalFileReaderUtilities;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.util.Pair;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class GlobalFileReader {

    private final GlobalFileReaderUtilities fileReaderUtilities;
    private final ReconFileRepository reconFileRepository;
    private final ReconTypeConfigProcessor reconTypeConfigProcessor;
    private final GlobalFileTypeReaders fileTypeReaders;

    private final FileConfigRepository fileConfigRepository;

    /**
     * Reads and parses a Finacle file using the provided configuration and context.
     *
     * @param reconType the reconciliation type (e.g., "Paypal", "Money_Gram", "KPLC")
     * @param fileType  the specific type of file to process (e.g., "FINALCE", "THIRDPARTY")
     * @param mgtType   the type of configuration to load (e.g., "reconciliation", "settlement", "posting" etc)
     * @return a list of {@link TransactionRecord} objects extracted from the input file
     * @throws IOException if the file cannot be read or parsed
     */
    public Pair<ReconTypeFileInfo, List<TransactionRecord>> readTransactionsFile(@NonNull Long glMaintenanceId,
                                                                                 @NonNull String mgtType, @NonNull List<File> files, @NonNull String action, GFRProductConfigRequest request) {

        ReconTypeFileInfo fileInfo = reconTypeConfigProcessor.globalFileProcessor(glMaintenanceId, request.getSourceType(), mgtType, action, request);

        List<TransactionRecord> transactionRecords = fileConfigRepository.findByGlMaintenanceIdAndFileType(glMaintenanceId, request.getSourceType())
                .map(reconFileConfig -> processTransactionsFiles(fileInfo, reconFileConfig, files, action))
                .orElseThrow(() -> new FileReaderException("Reconciliation Configurations for selected date not found for processing. Please contact system admin for support."));


        return Pair.of(fileInfo, transactionRecords);
    }

    @SneakyThrows
    private List<TransactionRecord> processTransactionsFiles(ReconTypeFileInfo fileInfo, FileConfig reconFileConfig, List<File> files, String action) {
        if (CollectionUtils.isEmpty(files)) {
            throw new FileNotFoundException("Files for selected date not available");
        }

        log.info("[Reading]- {} file for {}", reconFileConfig.getFileExtension(), reconFileConfig.getFileName());
        //TODO confirm on text files or generally files with quotes eg "Debit","200","087676900","2025-05-08"

        boolean isPreview = "Preview".equalsIgnoreCase(action);
        List<TransactionRecord> transactionRecordList = new ArrayList<>();
        List<String> allRawLines = new ArrayList<>();
        List<org.w3c.dom.Element> allXmlElements = new ArrayList<>();

        for (File file : files) {
            switch (reconFileConfig.getFileExtension().toLowerCase().replace(".", "")) {
                case "txt" -> {
                    if (isPreview) {
                        FileReadResult result = fileTypeReaders.processedTXTTransactionsFileWithRawLines(fileInfo, file);
                        transactionRecordList.addAll(result.getTransactions());
                        allRawLines.addAll(result.getRawFileLines());
                    } else {
                        transactionRecordList.addAll(fileTypeReaders.processedTXTTransactionsFile(fileInfo, file));
                    }
                }
                case "xlsx" -> {
                    if (isPreview) {
                        FileReadResult result = fileTypeReaders.processedXLSXTransactionsFileWithRawLines(fileInfo, file);
                        transactionRecordList.addAll(result.getTransactions());
                        allRawLines.addAll(result.getRawFileLines());
                    } else {
                        transactionRecordList.addAll(fileTypeReaders.processedXLSXTransactionsFile(fileInfo, file));
                    }
                }
                case "xls" -> {
                    if (isPreview) {
                        FileReadResult result = fileTypeReaders.processedXLSXTransactionsFileWithRawLines(fileInfo, file);
                        transactionRecordList.addAll(result.getTransactions());
                        allRawLines.addAll(result.getRawFileLines());
                    } else {
                        transactionRecordList.addAll(fileTypeReaders.processedXLSXTransactionsFile(fileInfo, file));
                    }
                }
                case "csv" -> {
                    if (isPreview) {
                        FileReadResult result = fileTypeReaders.processedCSVFinacleFileWithRawLines(fileInfo, file);
                        transactionRecordList.addAll(result.getTransactions());
                        allRawLines.addAll(result.getRawFileLines());
                    } else {
                        transactionRecordList.addAll(fileTypeReaders.processedCSVFinacleFile(fileInfo, file));
                    }
                }
                case "xml" -> {
                    if (isPreview) {
                        FileReadResult result = fileTypeReaders.processedXMLTransactionsFileWithRawElements(fileInfo, file);
                        transactionRecordList.addAll(result.getTransactions());
                        if (result.getXmlElements() != null) {
                            allXmlElements.addAll(result.getXmlElements());
                        }
                    } else {
                        transactionRecordList.addAll(fileTypeReaders.processedXMLTransactionsFile(fileInfo, file));
                    }
                }
                default -> {
                    throw new FileReaderException("Unsupported file extension: " + reconFileConfig.getFileExtension());
                }
            }
        }

        // Store raw data in fileInfo for preview operations
        if (isPreview) {
            if (!allRawLines.isEmpty()) {
                fileInfo.setRawFileLines(allRawLines);
                log.info("Captured {} raw file lines for preview", allRawLines.size());
            }
            if (!allXmlElements.isEmpty()) {
                fileInfo.setXmlElements(allXmlElements);
                log.info("Captured {} XML elements for preview", allXmlElements);
            }
        }

        return transactionRecordList;
    }
}
