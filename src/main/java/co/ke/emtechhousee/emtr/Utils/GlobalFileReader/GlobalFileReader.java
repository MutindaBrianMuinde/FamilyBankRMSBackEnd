package co.ke.emtechhousee.emtr.Utils.GlobalFileReader;

import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.repository.FileConfigRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileConfig.ReconFileRepository;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig.ReconTypeConfigProcessor;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig.ReconTypeFileInfo;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.Balances;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.FileProcessingResult;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.FileReadResult;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.TransactionRecord;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions.FileNotFoundException;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions.FileReaderException;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.GFRProductConfigRequest;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.services.BalanceBuilderService;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.utils.GlobalFileReaderUtilities;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.util.Pair;
import org.springframework.lang.NonNull;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

import java.io.File;
import java.io.IOException;
import java.time.LocalDate;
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
    private final BalanceBuilderService balanceBuilderService;
    private final XMLFileReader xmlFileReader;
    private final GlMaintenanceRepository glMaintenanceRepository;

    private final FileConfigRepository fileConfigRepository;


    public Pair<ReconTypeFileInfo, List<TransactionRecord>> readTransactionsFile(
            @NonNull Long glMaintenanceId, @NonNull String mgtType, @NonNull List<File> files, @NonNull String action, GFRProductConfigRequest request) {

        ReconTypeFileInfo fileInfo = reconTypeConfigProcessor.globalFileProcessor(glMaintenanceId, request.getSourceType(), mgtType, action, request);

        List<TransactionRecord> transactionRecords = fileConfigRepository.findByFileConfigIdAndGlMaintenanceIdAndFileType(request.getFileConfigId(), glMaintenanceId, request.getSourceType())
                .map(reconFileConfig -> processTransactionsFiles(fileInfo, reconFileConfig, files, action))
                .orElseThrow(() -> new FileReaderException("Reconciliation Configurations for selected date not found for processing. Please contact system admin for support."));


        return Pair.of(fileInfo, transactionRecords);
    }

    /**
     * Read transactions file and extract balances if configured.
     * This method processes files and optionally extracts opening and closing balances.
     *
     * @param glMaintenanceId The GL maintenance ID
     * @param mgtType Management type
     * @param files List of files to process
     * @param action Processing action (Process, Preview, etc.)
     * @param request The GFR product config request
     * @return FileProcessingResult containing transactions and balances
     */
    public FileProcessingResult readTransactionsFileWithBalances(
            @NonNull Long glMaintenanceId, @NonNull String mgtType, @NonNull List<File> files,
            @NonNull String action, GFRProductConfigRequest request, String reconDate) {

        ReconTypeFileInfo fileInfo = reconTypeConfigProcessor.globalFileProcessor(
                glMaintenanceId, request.getSourceType(), mgtType, action, request);

        FileProcessingResult result = fileConfigRepository.findByFileConfigIdAndGlMaintenanceIdAndFileType(request.getFileConfigId(),
                        glMaintenanceId, request.getSourceType())
                .map(reconFileConfig -> processTransactionsFilesWithBalances(fileInfo, reconFileConfig, files, action))
                .orElseThrow(() -> new FileReaderException(
                        "Reconciliation Configurations for selected date not found for processing. Please contact system admin for support."));

        GlMaintenance glMaintenance = glMaintenanceRepository.findById(glMaintenanceId).orElseThrow(() -> new ResourceNotFoundException("Gl maintenance not found"));

        // Resolve typed params for DATABASE_QUERY balance rules
        LocalDate parsedReconDate = null;
        try {
            if (reconDate != null) parsedReconDate = LocalDate.parse(reconDate);
        } catch (Exception ignored) {}
        String glAccount = glMaintenance.getGlNumber();

        // Re-run balance extraction with resolved params so DATABASE_QUERY rules can bind :glAccount / :reconDate
        // fileInfo.getRawFileLines() / getXmlElements() were populated by processTransactionsFilesWithBalances above
        List<String> rawLines = fileInfo.getRawFileLines() != null ? fileInfo.getRawFileLines() : new ArrayList<>();
        List<org.w3c.dom.Element> xmlElems = fileInfo.getXmlElements() != null ? fileInfo.getXmlElements() : new ArrayList<>();
        Balances balancesWithParams = extractBalancesIfConfigured(
                fileInfo, result.getTransactions(), rawLines, xmlElems, parsedReconDate, glAccount);
        if (balancesWithParams != null) {
            balancesWithParams.setAccount(glAccount);
            result.setBalances(balancesWithParams);
        }

        return result;
    }

    @SneakyThrows
    private List<TransactionRecord> processTransactionsFiles(ReconTypeFileInfo fileInfo, FileConfig reconFileConfig, List<File> files, String action) {
        FileProcessingResult result = processTransactionsFilesWithBalances(fileInfo, reconFileConfig, files, action);
        return result.getTransactions();
    }

    @SneakyThrows
    private FileProcessingResult processTransactionsFilesWithBalances(
            ReconTypeFileInfo fileInfo, FileConfig reconFileConfig, List<File> files, String action) {
        if (CollectionUtils.isEmpty(files)) {
            throw new FileNotFoundException("Files for selected date not available");
        }

        log.info("[Reading]- {} file for {}", reconFileConfig.getFileExtension(), reconFileConfig.getFileName());
        
        boolean isPreview = "Preview".equalsIgnoreCase(action);
        boolean isProcess = "Process".equalsIgnoreCase(action);
        boolean shouldExtractBalances = isPreview || isProcess;
        
        List<TransactionRecord> transactionRecordList = new ArrayList<>();
        List<String> allRawLines = new ArrayList<>();
        List<org.w3c.dom.Element> allXmlElements = new ArrayList<>();

        for (File file : files) {
            switch (reconFileConfig.getFileExtension().toLowerCase().replace(".", "")) {
                case "txt" -> {
                    if (shouldExtractBalances) {
                        FileReadResult result = fileTypeReaders.processedTXTTransactionsFileWithRawLines(fileInfo, file);
                        transactionRecordList.addAll(result.getTransactions());
                        allRawLines.addAll(result.getRawFileLines());
                    } else {
                        transactionRecordList.addAll(fileTypeReaders.processedTXTTransactionsFile(fileInfo, file));
                    }
                }
                case "xlsx" -> {
                    if (shouldExtractBalances) {
                        FileReadResult result = fileTypeReaders.processedXLSXTransactionsFileWithRawLines(fileInfo, file);
                        transactionRecordList.addAll(result.getTransactions());
                        allRawLines.addAll(result.getRawFileLines());
                    } else {
                        transactionRecordList.addAll(fileTypeReaders.processedXLSXTransactionsFile(fileInfo, file));
                    }
                }
                case "xls" -> {
                    if (shouldExtractBalances) {
                        FileReadResult result = fileTypeReaders.processedXLSXTransactionsFileWithRawLines(fileInfo, file);
                        transactionRecordList.addAll(result.getTransactions());
                        allRawLines.addAll(result.getRawFileLines());
                    } else {
                        transactionRecordList.addAll(fileTypeReaders.processedXLSXTransactionsFile(fileInfo, file));
                    }
                }
                case "csv" -> {
                    if (shouldExtractBalances) {
                        FileReadResult result = fileTypeReaders.processedCSVFinacleFileWithRawLines(fileInfo, file);
                        transactionRecordList.addAll(result.getTransactions());
                        allRawLines.addAll(result.getRawFileLines());
                    } else {
                        transactionRecordList.addAll(fileTypeReaders.processedCSVFinacleFile(fileInfo, file));
                    }
                }
                case "xml" -> {
                    if (shouldExtractBalances) {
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

        // Store raw data in fileInfo for preview/process operations
        if (shouldExtractBalances) {
            if (!allRawLines.isEmpty()) {
                fileInfo.setRawFileLines(allRawLines);
                log.info("Captured {} raw file lines for {}", allRawLines.size(), action);
            }
            if (!allXmlElements.isEmpty()) {
                fileInfo.setXmlElements(allXmlElements);
                log.info("Captured {} XML elements for {}", allXmlElements.size(), action);
            }
        }

        // Extract balances if balance config is present and enabled
        Balances balances = extractBalancesIfConfigured(fileInfo, transactionRecordList, allRawLines, allXmlElements, null, null);

        return FileProcessingResult.builder()
                .transactions(transactionRecordList)
                .balances(balances)
                 .build();
    }

    /**
     * Extract balances from file data if balance configuration is present and enabled.
     *
     * @param fileInfo File configuration info containing balance config
     * @param transactions Processed transaction records
     * @param rawFileLines Raw file lines (for text-based balance extraction)
     * @param xmlElements XML elements (for XML-based balance extraction)
     * @return Balances object, or a default Balances(0,0) if extraction is disabled/not configured
     */
    private Balances extractBalancesIfConfigured(
            ReconTypeFileInfo fileInfo,
            List<TransactionRecord> transactions,
            List<String> rawFileLines,
            List<org.w3c.dom.Element> xmlElements,
            LocalDate reconDate,
            String glAccount) {

        // Check if balance config exists and is enabled
        if (fileInfo.getBalanceConfig() == null) {
            log.debug("Balance configuration is not present");
            return Balances.builder()
                     .openingBalance(0.0)
                    .closingBalance(0.0)
                    .build();
        }
        
        if (!fileInfo.getBalanceConfig().getEnabled()) {
            log.debug("Balance extraction is disabled");
            return Balances.builder()
                     .openingBalance(0.0)
                    .closingBalance(0.0)
                    .build();
        }
        
        // Validate individual balance rules
//        log.warn("Opening Balnce Rule {}",fileInfo.getBalanceConfig().getOpeningBalanceRule());
//        log.warn("Opening Balance rule enabled :::: {}",fileInfo.getBalanceConfig().getOpeningBalanceRule().getEnabled());
        boolean hasOpeningRule = fileInfo.getBalanceConfig().getOpeningBalanceRule() != null 
                && fileInfo.getBalanceConfig().getOpeningBalanceRule().getEnabled();
        boolean hasClosingRule = fileInfo.getBalanceConfig().getClosingBalanceRule() != null 
                && fileInfo.getBalanceConfig().getClosingBalanceRule().getEnabled();
        log.warn("Has Opening Rule ?? {}", hasOpeningRule);
        if (!hasOpeningRule && !hasClosingRule) {
            log.warn("Balance extraction is enabled but no opening or closing balance rules are configured/enabled");
            return Balances.builder()
                     .openingBalance(0.0)
                    .closingBalance(0.0)
                    .build();
        }

        try {
            String account = fileInfo.getTrantypeColName() != null ? 
                    fileInfo.getTrantypeColName() : "default";
            String delimiter = fileInfo.getDelimiter() != null ? fileInfo.getDelimiter() : ";";
            List<co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig.LineFilterRuleInfo> lineFilters = 
                    fileInfo.getLineFilters() != null ? fileInfo.getLineFilters() : new ArrayList<>();

            // Determine extraction method based on file type
            if (xmlElements != null && !xmlElements.isEmpty() && fileInfo.isXmlParsing()) {
                log.info("Extracting balances from XML elements using configured rules (Opening: {}, Closing: {})", 
                        hasOpeningRule, hasClosingRule);
                return balanceBuilderService.extractBalancesFromXML(
                        fileInfo.getBalanceConfig(),
                        transactions,
                        xmlElements,
                        xmlFileReader,
                        account);
            } else if (rawFileLines != null && !rawFileLines.isEmpty()) {
                log.info("Extracting balances from raw file lines using configured rules (Opening: {}, Closing: {})", 
                        hasOpeningRule, hasClosingRule);
                log.info("Line filters count: {}", lineFilters.size());
                return balanceBuilderService.extractBalances(
                        fileInfo.getBalanceConfig(),
                        transactions,
                        rawFileLines,
                        account,
                        delimiter,
                        lineFilters,
                        reconDate,
                        glAccount);
            } else {
                log.warn("No raw data available for balance extraction, attempting running balance only");
                return balanceBuilderService.extractBalances(
                        fileInfo.getBalanceConfig(),
                        transactions,
                        new ArrayList<>(),
                        account,
                        delimiter,
                        lineFilters,
                        reconDate,
                        glAccount);
            }
        } catch (Exception e) {
            log.error("Error extracting balances: {}", e.getMessage(), e);
            return Balances.builder()
                     .openingBalance(0.0)
                    .closingBalance(0.0)
                    .build();
        }
    }
}
