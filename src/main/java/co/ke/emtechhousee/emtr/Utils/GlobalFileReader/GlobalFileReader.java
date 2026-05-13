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

        GlMaintenance glMaintenance = glMaintenanceRepository.findById(glMaintenanceId)
                .orElseThrow(() -> new ResourceNotFoundException("Gl maintenance not found"));

        // Resolve typed params for DATABASE_QUERY balance rules
        LocalDate parsedReconDate = null;
        try {
            if (reconDate != null) parsedReconDate = LocalDate.parse(reconDate);
        } catch (Exception ignored) {}
        String glAccount = glMaintenance.getGlNumber();
        final LocalDate effectiveReconDate = parsedReconDate;
        final String effectiveGlAccount = glAccount;

        FileProcessingResult result = fileConfigRepository.findByFileConfigIdAndGlMaintenanceIdAndFileType(request.getFileConfigId(),
                        glMaintenanceId, request.getSourceType())
                .map(reconFileConfig -> processTransactionsFilesWithBalances(fileInfo, reconFileConfig, files, action, effectiveReconDate, effectiveGlAccount))
                .orElseThrow(() -> new FileReaderException(
                        "Reconciliation Configurations for selected date not found for processing. Please contact system admin for support."));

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
        FileProcessingResult result = processTransactionsFilesWithBalances(fileInfo, reconFileConfig, files, action, null, null);
        return result.getTransactions();
    }

    @SneakyThrows
    private FileProcessingResult processTransactionsFilesWithBalances(
            ReconTypeFileInfo fileInfo, FileConfig reconFileConfig, List<File> files, String action, LocalDate reconDate, String glAccount) {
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
                        // Use multi-sheet reader when dataSheetIndexes is configured (even 1 sheet)
                        // so the exact configured sheet index is honoured, not the legacy sheetIndex field
                        FileReadResult result = (fileInfo.getDataSheetIndexes() != null && !fileInfo.getDataSheetIndexes().isEmpty())
                                ? fileTypeReaders.processedXLSXMultiSheetTransactionsFileWithRawLines(fileInfo, file)
                                : fileTypeReaders.processedXLSXTransactionsFileWithRawLines(fileInfo, file);
                        transactionRecordList.addAll(result.getTransactions());
                        allRawLines.addAll(result.getRawFileLines());
                    } else {
                        transactionRecordList.addAll(fileTypeReaders.processedXLSXTransactionsFile(fileInfo, file));
                    }
                }
                case "xls" -> {
                    if (shouldExtractBalances) {
                        FileReadResult result = (fileInfo.getDataSheetIndexes() != null && !fileInfo.getDataSheetIndexes().isEmpty())
                                ? fileTypeReaders.processedXLSXMultiSheetTransactionsFileWithRawLines(fileInfo, file)
                                : fileTypeReaders.processedXLSXTransactionsFileWithRawLines(fileInfo, file);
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

            // If a separate balance sheet is configured, read its raw lines now.
            // Use fileInfo.getBalanceSheetIndex() — a plain Integer field — to avoid any
            // JPA-entity-proxy indirection that can occur with fileInfo.getBalanceConfig().getBalanceSheetIndex().
            String fileExt = reconFileConfig.getFileExtension().toLowerCase().replace(".", "");
            Integer configuredBalanceSheetIndex = fileInfo.getBalanceSheetIndex();

            if ((fileExt.equals("xlsx") || fileExt.equals("xls"))
                    && configuredBalanceSheetIndex != null) {
                if (configuredBalanceSheetIndex < 0) {
                    throw new co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions.FileReaderException(
                            "Balance sheet index must be 0 or greater, but got: " + configuredBalanceSheetIndex +
                            ". Please enter a valid sheet index (0 = first sheet, 1 = second sheet, etc.).");
                }

                List<String> balanceSheetLines = new ArrayList<>();
                for (File file : files) {
                    balanceSheetLines.addAll(fileTypeReaders.readExcelSheetAsRawLines(
                            file, configuredBalanceSheetIndex, fileInfo.getDelimiter()));
                }
                fileInfo.setBalanceSheetRawLines(balanceSheetLines);
            } else {
                log.info("[Balance sheet] No dedicated balance sheet — using transaction raw lines for balance extraction (fileExt={}, balanceSheetIndex={})",
                        fileExt, configuredBalanceSheetIndex);
            }
        }

        // Extract balances if balance config is present and enabled
        log.info("[BalanceExtraction] process-time context: reconDate={}, glAccount={}", reconDate, glAccount);
        Balances balances = extractBalancesIfConfigured(fileInfo, transactionRecordList, allRawLines, allXmlElements, reconDate, glAccount);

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
        
           boolean hasOpeningRule = fileInfo.getBalanceConfig().getOpeningBalanceRule() != null
                && fileInfo.getBalanceConfig().getOpeningBalanceRule().getEnabled();
        boolean hasClosingRule = fileInfo.getBalanceConfig().getClosingBalanceRule() != null 
                && fileInfo.getBalanceConfig().getClosingBalanceRule().getEnabled();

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
                // Use dedicated balance sheet lines when configured, otherwise use transaction data lines.
                // When reading from a dedicated balance sheet, do NOT apply transaction line filters —
                // those are designed for the transaction sheet layout, not the balance sheet.
                boolean usingDedicatedBalanceSheet = fileInfo.getBalanceSheetRawLines() != null
                        && !fileInfo.getBalanceSheetRawLines().isEmpty();
                List<String> linesForBalance = usingDedicatedBalanceSheet
                        ? fileInfo.getBalanceSheetRawLines()
                        : rawFileLines;
                // Always pass lineFilters — BalanceBuilderService.applyLineFilters calls
                // applyPreProcessingFiltersOnly which only applies skip_header/skip_footer.
                // This correctly strips any header row from both the transaction sheet and
                // the dedicated balance sheet.
                List<co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig.LineFilterRuleInfo> balanceLineFilters = lineFilters;
                log.info("Balance extraction: using {} ({} lines, balanceSheetIndex={}), filters count: {}",
                        usingDedicatedBalanceSheet ? "dedicated balance sheet" : "transaction raw lines",
                        linesForBalance.size(), fileInfo.getBalanceSheetIndex(), balanceLineFilters.size());
                if (!linesForBalance.isEmpty()) {
                    log.info("[BalanceLines] idx=0 : '{}'", linesForBalance.get(0));
                    if (linesForBalance.size() > 1) {
                        log.info("[BalanceLines] idx={}: '{}'", linesForBalance.size() - 1, linesForBalance.get(linesForBalance.size() - 1));
                    }
                }
                return balanceBuilderService.extractBalances(
                        fileInfo.getBalanceConfig(),
                        transactions,
                        linesForBalance,
                        account,
                        delimiter,
                        balanceLineFilters,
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
