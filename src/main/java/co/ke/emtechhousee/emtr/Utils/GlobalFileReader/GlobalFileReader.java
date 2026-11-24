package co.ke.emtechhousee.emtr.Utils.GlobalFileReader;

import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.repository.FileConfigRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileConfig.ReconFileRepository;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig.LineFilterRuleInfo;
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
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.services.GfrAiReadService;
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

    private final GfrAiReadService gfrAiReadService;


    public Pair<ReconTypeFileInfo, List<TransactionRecord>> readTransactionsFile(
            @NonNull Long glMaintenanceId, @NonNull String mgtType, @NonNull List<File> files, @NonNull String action, GFRProductConfigRequest request) {

        ReconTypeFileInfo fileInfo = reconTypeConfigProcessor.globalFileProcessor(glMaintenanceId, request.getSourceType(), mgtType, action, request);

        List<TransactionRecord> transactionRecords = fileConfigRepository.findByFileConfigIdAndGlMaintenanceIdAndFileType(request.getFileConfigId(), glMaintenanceId, request.getSourceType())
                .map(reconFileConfig -> processTransactionsFiles(fileInfo, reconFileConfig, files, action))
                .orElseThrow(() -> new FileReaderException("Reconciliation Configurations for selected date not found for processing. Please contact system admin for support."));


        return Pair.of(fileInfo, transactionRecords);
    }

    public FileProcessingResult readTransactionsFileWithBalances(
            @NonNull Long glMaintenanceId, @NonNull String mgtType, @NonNull List<File> files,
            @NonNull String action, GFRProductConfigRequest request, String reconDate) {

        ReconTypeFileInfo fileInfo = reconTypeConfigProcessor.globalFileProcessor(
                glMaintenanceId, request.getSourceType(), mgtType, action, request);

        GlMaintenance glMaintenance = glMaintenanceRepository.findById(glMaintenanceId).orElseThrow(() -> new ResourceNotFoundException("Gl maintenance not found"));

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
                .map(reconFileConfig -> processTransactionsFilesWithBalances(fileInfo, reconFileConfig, files, action, effectiveReconDate, glMaintenanceId, effectiveGlAccount))
                .orElseThrow(() -> new FileReaderException(
                        "Reconciliation Configurations for selected date not found for processing. Please contact system admin for support."));

        // Only extract single-balance if NOT in multi-balance mode
        // (multi-balance extraction already happened inside processTransactionsFilesWithBalances)
        if (fileInfo.getBalanceConfig() == null
                || !Boolean.TRUE.equals(fileInfo.getBalanceConfig().getMultiBalanceMode())) {
            List<String> rawLines = fileInfo.getRawFileLines() != null ? fileInfo.getRawFileLines() : new ArrayList<>();
            List<org.w3c.dom.Element> xmlElems = fileInfo.getXmlElements() != null ? fileInfo.getXmlElements() : new ArrayList<>();
            Balances balancesWithParams = extractBalancesIfConfigured(
                    fileInfo, result.getTransactions(), rawLines, xmlElems, parsedReconDate, glMaintenanceId, glAccount);
            if (balancesWithParams != null) {
                balancesWithParams.setAccount(glAccount);
                result.setBalances(balancesWithParams);
            }
        } else {
            log.info("Multi-balance mode active — skipping single-balance extraction. {} entries in balancesList",
                    result.getBalancesList() != null ? result.getBalancesList().size() : 0);
        }

        return result;
    }

    @SneakyThrows
    private List<TransactionRecord> processTransactionsFiles(ReconTypeFileInfo fileInfo, FileConfig reconFileConfig, List<File> files, String action) {
        FileProcessingResult result = processTransactionsFilesWithBalances(fileInfo, reconFileConfig, files, action, null, null, null);
        return result.getTransactions();
    }

    @SneakyThrows
    private FileProcessingResult processTransactionsFilesWithBalances(
            ReconTypeFileInfo fileInfo, FileConfig reconFileConfig, List<File> files, String action, LocalDate reconDate, Long glMaintenanceId, String glAccount) {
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
            // Always-read-with-AI: the AI transcribes the file straight into column-aligned
            // lines, which then flow through the standard filter/extraction pipeline.
            if (Boolean.TRUE.equals(fileInfo.getAlwaysUseAiRead())) {
                fileInfo.setDelimiter(GfrAiReadService.AI_COLUMN_DELIMITER);
                fileInfo.setParsingMethod("delimited");
                List<String> aiLines = gfrAiReadService.readTransactionLines(fileInfo, file);
                FileReadResult result = fileTypeReaders.processedLinesTransactionsFileWithRawLines(fileInfo, aiLines);
                transactionRecordList.addAll(result.getTransactions());
                allRawLines.addAll(result.getRawFileLines());
                continue;
            }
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
                case "pdf" -> {
                    // "pdf" parsing method: text layer extracted page-by-page, then parsed with the
                    // configured delimiter/columns like a text file.
                    FileReadResult result = fileTypeReaders.processedPDFTransactionsFileWithRawLines(fileInfo, file);
                    transactionRecordList.addAll(result.getTransactions());
                    if (shouldExtractBalances) {
                        allRawLines.addAll(result.getRawFileLines());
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

        if (shouldExtractBalances) {
            if (!allRawLines.isEmpty()) {
                fileInfo.setRawFileLines(allRawLines);
                log.info("Captured {} raw file lines for {}", allRawLines.size(), action);
            }
            if (!allXmlElements.isEmpty()) {
                fileInfo.setXmlElements(allXmlElements);
                log.info("Captured {} XML elements for {}", allXmlElements.size(), action);
            }

            String fileExt = reconFileConfig.getFileExtension().toLowerCase().replace(".", "");
            Integer configuredBalanceSheetIndex = fileInfo.getBalanceSheetIndex();

            if ((fileExt.equals("xlsx") || fileExt.equals("xls"))
                    && configuredBalanceSheetIndex != null) {
                if (configuredBalanceSheetIndex < 0) {
                    throw new FileReaderException(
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
        List<Balances> multiBalances = extractMultiBalancesIfConfigured(fileInfo);
        Balances balances = multiBalances != null ? null
                : extractBalancesIfConfigured(fileInfo, transactionRecordList, allRawLines, allXmlElements, reconDate, glMaintenanceId, glAccount);

        return FileProcessingResult.builder()
                .transactions(transactionRecordList)
                .balances(balances)
                .balancesList(multiBalances != null ? multiBalances : new java.util.ArrayList<>())
                .build();
    }

    private List<Balances> extractMultiBalancesIfConfigured(ReconTypeFileInfo fileInfo) {
        if (fileInfo.getBalanceConfig() == null
                || !Boolean.TRUE.equals(fileInfo.getBalanceConfig().getEnabled())
                || !Boolean.TRUE.equals(fileInfo.getBalanceConfig().getMultiBalanceMode())) {
            return null;
        }

        // Determine which lines to use for extraction
        boolean usingDedicatedBalanceSheet = fileInfo.getBalanceSheetRawLines() != null
                && !fileInfo.getBalanceSheetRawLines().isEmpty();
        List<String> linesForBalance = usingDedicatedBalanceSheet
                ? fileInfo.getBalanceSheetRawLines()
                : (fileInfo.getRawFileLines() != null ? fileInfo.getRawFileLines() : new java.util.ArrayList<>());

        String delimiter = fileInfo.getDelimiter() != null ? fileInfo.getDelimiter() : ";";

//        log.info("Multi-balance extraction: using {} ({} lines)",
//                usingDedicatedBalanceSheet ? "dedicated balance sheet" : "transaction raw lines",
//                linesForBalance.size());

        return balanceBuilderService.extractMultipleBalances(
                fileInfo.getBalanceConfig(), linesForBalance, delimiter);
    }

    private Balances extractBalancesIfConfigured(ReconTypeFileInfo fileInfo, List<TransactionRecord> transactions,
            List<String> rawFileLines, List<org.w3c.dom.Element> xmlElements, LocalDate reconDate, Long glMaintenanceId, String glAccount) {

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
            List<LineFilterRuleInfo> lineFilters =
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
                boolean usingDedicatedBalanceSheet = fileInfo.getBalanceSheetRawLines() != null
                        && !fileInfo.getBalanceSheetRawLines().isEmpty();
                // When useTransactionFilters=true, use transaction raw lines (filters match transaction columns)
                boolean useFullFilters = fileInfo.getBalanceConfig() != null
                        && Boolean.TRUE.equals(fileInfo.getBalanceConfig().getUseTransactionFilters());
                List<String> linesForBalance;
                if (useFullFilters) {
                    linesForBalance = rawFileLines;
                    log.info("[Balance] useTransactionFilters=true — using transaction raw lines for balance extraction");
                } else {
                    linesForBalance = usingDedicatedBalanceSheet
                            ? fileInfo.getBalanceSheetRawLines()
                            : rawFileLines;
                }

                List<LineFilterRuleInfo> balanceLineFilters = lineFilters;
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
                        glMaintenanceId,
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
                        glMaintenanceId,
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
