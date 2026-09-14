package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.NostroFileReader.service;

import co.ke.emtechhousee.emtr.Auditing.AuditTrail.AuditTrailProvider;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventStatus;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventType;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.repository.FileConfigRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.DTOs.SourceLocationFileConfigDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.SourceLocation;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Repository.SourceLocationRepository;
import co.ke.emtechhousee.emtr.Utils.GLBalances.Repo.GLBalanceRepository;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.NostroFileReader.dto.ColumnDetails;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.NostroFileReader.model.NostroFileColumnConfig;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.NostroFileReader.repo.NostroFileColumnConfigRepo;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.Balances;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.TransactionRecord;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.nostro.NostroStmtFileReaderResult;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.data.nostro.NostroStmtReaderOutput;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions.FileDateFormatException;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.components.TransactionFilePreview;
import co.ke.emtechhousee.emtr.exceptions.api.ApiException;
import com.prowidesoftware.swift.model.MtSwiftMessage;
import com.prowidesoftware.swift.model.SwiftMessage;
import com.prowidesoftware.swift.model.SwiftTagListBlock;
import com.prowidesoftware.swift.model.Tag;
import com.prowidesoftware.swift.model.field.*;
import com.prowidesoftware.swift.model.mt.mt3xx.MT300;
import com.prowidesoftware.swift.model.mt.mt3xx.MT320;
import com.prowidesoftware.swift.model.mt.mt9xx.MT940;
import com.prowidesoftware.swift.model.mt.mt9xx.MT950;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import java.io.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.text.DecimalFormat;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static java.util.Map.entry;

@Slf4j
@Service
@RequiredArgsConstructor
public class NostroFileReader {
    private final FileConfigRepository fileConfigRepository;
    private final SourceLocationRepository sourceLocationRepository;
    private final AuditTrailProvider audit;
    private final TransactionFilePreview transactionFilePreview;
    private final NostroFileColumnConfigRepo nostroFileColumnConfigRepo;
    private final GLBalanceRepository glBalanceRepository;

    private static final Map<String, ColumnDetails> COLUMN_DETAILS = Map.ofEntries(

            //Defined Columns
            entry("statementAccount", new ColumnDetails("Statement Account", "text")),
            entry("tranAmount", new ColumnDetails("Transaction Amount", "number")),
            entry("rrn", new ColumnDetails("RRN", "text")),
            entry("tranType", new ColumnDetails("Transaction Type", "text")),
            entry("refNum", new ColumnDetails("Reference Number", "text")),
            entry("valueDate", new ColumnDetails("Value Date", "date")),
            entry("tranParticular", new ColumnDetails("Transaction Particular/Party A BIC", "text")),
            entry("glAccount", new ColumnDetails("GL Account", "text")),
            entry("tranDate", new ColumnDetails("Transaction Date", "date")),
            entry("tranId", new ColumnDetails("Transaction ID", "text")),
            entry("transactionCurrency", new ColumnDetails("Transaction Currency", "text")),
            entry("fxAmount", new ColumnDetails("Forex Amount", "number")),
            entry("refCurrency", new ColumnDetails("Forex Currency", "text")),
            entry("rate", new ColumnDetails("Rate", "number")),
            entry("tranParticular2", new ColumnDetails("User ID/Party B BIC", "text")),
            entry("tranRemarks", new ColumnDetails("Incoming Reference/Receiving Agent 1 BIC", "text")),
            entry("tranEventCode", new ColumnDetails("Receiving Agent 2 BIC", "text")),
            entry("feeAmount", new ColumnDetails("Interest Amount", "number")),
            entry("accountCurrency", new ColumnDetails("Interest Currency", "text")),
            entry("consumerId", new ColumnDetails("Beneficiary Institution BIC", "text")),

            //Ambiguous Columns
            entry("columnA", new ColumnDetails("Sequence No.", "number")),
            entry("columnB", new ColumnDetails("Stmt No.", "number")),
            entry("columnF", new ColumnDetails("File Name", "text")),
            entry("columnG", new ColumnDetails("Message Type", "text")),
            entry("columnH", new ColumnDetails("File Ref", "text")),
            entry("columnI", new ColumnDetails("Sender", "text")),
            entry("columnJ", new ColumnDetails("Receiver", "text")),
            entry("columnK", new ColumnDetails("Supplementary Details", "text")),
            entry("columnL", new ColumnDetails("Servicing Institution", "text")),
            entry("columnM", new ColumnDetails("Swift Message Type", "text")),
            entry("columnN", new ColumnDetails("Transaction Code", "text")),
            entry("columnW", new ColumnDetails("Type of Operation", "text")),
            entry("columnX", new ColumnDetails("Maturity Date", "text")),
            entry("columnY", new ColumnDetails("Next Interest Due Date", "text")),
            entry("columnZ", new ColumnDetails("Day Count Fraction", "text"))
    );

    public NostroStmtReaderOutput processNostroFiles(
            List<GlMaintenance> glMaintenances,
            Set<Long> glMaintenanceIds,
            ModuleType moduleType,
            String reconDate,
            String action,
            SourceType sourceType
    ) {

        try {

            log.info("********** Processing Nostro Statement Files For {} Module For Date {} **********",
                    moduleType.getModuleName(), reconDate
            );

            String folderPath1 = "";
            String folderPath2 = "";
            String folderPath3 = "";

            List<FileConfig> fileConfigs = fileConfigRepository.findDistinctByFileNameAmongMatching(
                    glMaintenanceIds,
                    FileConfig.FileType.THIRDPARTY,
                    SourceType.DESTINATION
            );

            if (fileConfigs.isEmpty()) {
                throw new ApiException(
                        HttpStatus.NOT_FOUND,
                        "Third-party file config(s) not found!",
                        "THIRD_PARTY_FILE_CONFIGS_NOT_FOUND"
                );
            }

            for (int i = 0; i < fileConfigs.size(); i++) {
                FileConfig fileConfig = fileConfigs.get(i);

                SourceLocation sourceLocation = sourceLocationRepository.findByReconFileConfigId(fileConfig.getId())
                        .orElseThrow(() -> new ApiException(
                                HttpStatus.NOT_FOUND,
                                "Third-party source location(s) not found!",
                                "SOURCE_LOCATION_NOT_FOUND"
                        ));


                String folderPath = sourceLocation.getLocalPath();

                // Resolve path with placeholders if they exist
                if (folderPath.contains("{")) {
                    folderPath = transactionFilePreview.resolvePath(folderPath, reconDate, null);
                    log.info("Resolved path from '{}' to '{}'", sourceLocation.getLocalPath(), folderPath);

                } else {
                    // Legacy path handling (backward compatibility) - only if no placeholders were used
                    folderPath = folderPath + fileConfig.getFileName() + formatFileDate(reconDate, fileConfig.getFileDateFormat());
                    log.info("Legacy path encountered");
                }


                if (i == 0) {
                    folderPath1 = folderPath;
                    File folder1 = new File(folderPath1);
                    if (!folder1.exists() || !folder1.isDirectory()) {
                        throw new RuntimeException("Directory not found: " + folder1.getAbsolutePath());
                    }
                } else if (i == 1) {
                    folderPath2 = folderPath;
                    File folder2 = new File(folderPath2);
                    if (!folder2.exists() || !folder2.isDirectory()) {
                        throw new RuntimeException("Directory not found: " + folder2.getAbsolutePath());
                    }
                } else {
                    folderPath3 = folderPath;
                    File folder3 = new File(folderPath3);
                    if (!folder3.exists() || !folder3.isDirectory()) {
                        throw new RuntimeException("Directory not found: " + folder3.getAbsolutePath());
                    }

                    break;
                }

            }

            //Read the statement files
            NostroStmtReaderOutput nostroStmtReaderOutput = readStatementFiles(
                    folderPath1, folderPath2, folderPath3, reconDate,
                    glMaintenances, moduleType, action, sourceType
            );

            log.info("********** Done Processing Nostro Statement Files For {} Module For Date {} **********",
                    moduleType.getModuleName(), reconDate
            );

            audit.log("NOSTRO_STMT_FILE_READER",
                    AuditEventType.READ,
                    AuditEventStatus.SUCCESS,
                    null,
                    String.format("Processed Nostro statement files for %s module for date %s",
                            moduleType.getModuleName(),
                            reconDate
                    )
            );

            return nostroStmtReaderOutput;

        } catch (Exception e) {
            log.error("Error encountered when processing Nostro statement files: {}", e.getLocalizedMessage(), e);
            audit.log("NOSTRO_STMT_FILE_READER",
                    AuditEventType.READ,
                    AuditEventStatus.FAILED,
                    null,
                    String.format("Failed to process Nostro statement files for %s module for date %s",
                            moduleType.getModuleName(),
                            reconDate
                    )
            );
            throw new RuntimeException(e);
        }

    }

    public NostroStmtReaderOutput readStatementFiles(
            String folderPath1,
            String folderPath2,
            String folderPath3,
            String reconDate,
            List<GlMaintenance> glMaintenances,
            ModuleType moduleType,
            String action,
            SourceType sourceType
    ) throws IOException, ParserConfigurationException, SAXException, ParseException {

        log.info("\n");
        File folder = new File(folderPath1);
        File[] files = folder.listFiles();
        log.info("---------- Folder Path 1: {} ----------", folder.getPath());

        Map<Long, List<TransactionRecord>> transactionsByGl = new HashMap<>();
        Map<Long, Balances> balancesByGl = new HashMap<>();
        Map<Long, Double> accountClosingBalances = new HashMap<>();
        Map<Long, Double> accountOpeningBalances = new HashMap<>();
        Map<String, List<Integer>> missingFileSqNumbers = new HashMap<>();
        Map<String, Map<Integer, List<String>>> duplicateFileSqNumbers = new HashMap<>(); //Outer Map Key->ac, Inner Map Key->sqNo, Inner Map Value->fileNames
        Map<String, Map<Integer, List<String>>> fileSqNumbers = new HashMap<>(); //Outer Map Key->ac, Inner Map Key->sqNo, Inner Map Value->fileNames
        Map<String, Map<Integer, List<String>>> fileStmtNumbers = new HashMap<>(); //Outer Map Key->ac, Inner Map Key->sqNo, Inner Map Value->fileNames

        Map<String, Long> glIdFromStmtAcMap = new HashMap<>();
        for (GlMaintenance glMaintenance : glMaintenances) {
            glIdFromStmtAcMap.put(glMaintenance.getStatementAccountNumber(), glMaintenance.getId());
        }

        if (files != null) {
            readStmtFiles(
                    reconDate, glIdFromStmtAcMap, files, accountClosingBalances, accountOpeningBalances, 
                    transactionsByGl, fileSqNumbers, fileStmtNumbers, moduleType, sourceType
            );
        }

        log.info("Total configured gls: {}", glMaintenances.size());

        boolean folderPath2Read = false;

        for (Map.Entry<String, Long> entry : glIdFromStmtAcMap.entrySet()){
            Long glId = entry.getValue();

            if (!transactionsByGl.containsKey(glId) && !accountClosingBalances.containsKey(glId)){

                log.info("\n");
                if (!folderPath2Read && !folderPath2.isBlank()) {
                    System.out.println("Missing files in folder path 1. Reading folder path 2.....");

                    File folder2 = new File(folderPath2);
                    File[] files2 = folder2.listFiles();
                    log.info("---------- Folder Path 2: {} ----------", folder2.getPath());
                    if (files2 != null) {
                        readStmtFiles(
                                reconDate, glIdFromStmtAcMap, files2, accountClosingBalances, 
                                accountOpeningBalances, transactionsByGl, fileSqNumbers,
                                fileStmtNumbers, moduleType, sourceType
                        );
                    } else {
                        log.error("An issue occurred when trying to access files in folder path 2");
                    }

                    folderPath2Read = true;

                } else if (folderPath2Read && !folderPath3.isBlank()){
                    System.out.println("Missing files in folder path 2. Reading folder path 3.....");

                    File folder3 = new File(folderPath3);
                    File[] files3 = folder3.listFiles();
                    log.info("---------- Folder Path 3: {} ----------", folder3.getPath());
                    if (files3 != null) {
                        readStmtFiles(
                                reconDate, glIdFromStmtAcMap, files3, accountClosingBalances, 
                                accountOpeningBalances, transactionsByGl, fileSqNumbers,
                                fileStmtNumbers, moduleType, sourceType
                        );
                    } else {
                        log.error("An issue occurred when trying to access files in folder path 3");
                    }

                    break;

                } else {
                    break;
                }
            }
        }


        Set<String> accountsWithoutFiles = recordBalances(
                transactionsByGl,
                balancesByGl,
                glIdFromStmtAcMap,
                accountClosingBalances,
                accountOpeningBalances
        );

        //Check for missing sq no.
        if (action.equalsIgnoreCase("Variance Check")) {
            checkForMissingSqNumbersPerAccount(
                    fileSqNumbers,
                    missingFileSqNumbers,
                    fileStmtNumbers,
                    accountClosingBalances,
                    glIdFromStmtAcMap,
                    duplicateFileSqNumbers
            );
        }


        return new NostroStmtReaderOutput(
                accountsWithoutFiles, missingFileSqNumbers, duplicateFileSqNumbers,
                transactionsByGl, balancesByGl
        );
    }

    private void readStmtFiles(
            String reconDate,
            Map<String, Long> glIdFromStmtAcMap,
            File[] files,
            Map<Long, Double> accountClosingBalances,
            Map<Long, Double> accountOpeningBalances,
            Map<Long, List<TransactionRecord>> transactionsByGl,
            Map<String, Map<Integer, List<String>>> fileSqNumbers,
            Map<String, Map<Integer, List<String>>> fileStmtNumbers,
            ModuleType moduleType,
            SourceType sourceType
    ) throws IOException, ParserConfigurationException, SAXException, ParseException {

        Map<Long, List<TransactionRecord>> fileTransactionsByGl = new HashMap<>();
        Map<String, Path> filesToMove = new HashMap<>();
        Map<String, Map<Integer, List<String>>> sqNumbers = new HashMap<>();
        Map<String, Map<Integer, List<String>>> stmtNumbers = new HashMap<>();

        log.info("Total files: {}", files.length);
        int count = 0;

        Map<String, BigDecimal> minOpBalanceStmtNum = new HashMap<>();
        Map<String, BigDecimal> maxClBalanceStmtNum = new HashMap<>();

        for (File file : files) {

            if (file.isFile()) {
                count++;
                log.info("Reading Stmt File Number {}: {}", count, file.getName());

                if (file.getName().toUpperCase().endsWith(".TXT")) {
                    //MT
                    StringBuilder content = new StringBuilder();

                    try (BufferedReader reader = new BufferedReader(new FileReader(file))) {
                        String line;
                        while ((line = reader.readLine()) != null) {
                            content.append(line).append("\n");
                        }

                        SwiftMessage sm = SwiftMessage.parse(content.toString());
                        if (sm.isServiceMessage()) {
                            sm = SwiftMessage.parse(sm.getUnparsedTexts().getAsFINString());
                        }
                        MtSwiftMessage message = new MtSwiftMessage(sm);

                        NostroStmtFileReaderResult result = null;

                        if (Objects.equals(sm.getType(), "940")) {
                            result = mt940Processor(
                                    message, glIdFromStmtAcMap, file.getName(), reconDate, file.toPath(),
                                    filesToMove, sqNumbers, stmtNumbers, fileTransactionsByGl
                            );

                        } else if (Objects.equals(sm.getType(), "950")) {
                            result = mt950Processor(
                                    message, glIdFromStmtAcMap, file.getName(), reconDate, file.toPath(),
                                    filesToMove, sqNumbers, stmtNumbers, fileTransactionsByGl, moduleType
                            );

                        } else {
                            Long glId = glIdFromStmtAcMap.values().stream().findFirst().orElseThrow(() -> new ApiException(
                                    HttpStatus.NOT_FOUND,
                                    "GL not found!",
                                    "GL_NOT_FOUND"
                            ));

                            if (Objects.equals(sm.getType(), "300")) {
                                    result = mt300Processor(message, file.getName(), fileTransactionsByGl, glId, sourceType, reconDate, file.toPath(), filesToMove);
                            } else if (Objects.equals(sm.getType(), "320")) {
                                    result = mt320Processor(message, file.getName(), fileTransactionsByGl, glId, sourceType, reconDate, file.toPath(), filesToMove);
                            }
                        }

                        checkIfIsFirstOrLastSequence(accountClosingBalances, accountOpeningBalances, result);


                    } catch (ParseException e) {
                        throw new RuntimeException(e);
                    }

                } else if (file.getName().toUpperCase().endsWith(".XML")) {
                    //XML
                    DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
                    factory.setNamespaceAware(true);

                    // Create a DocumentBuilder
                    DocumentBuilder builder = factory.newDocumentBuilder();

                    // Parse the XML file
                    String content = Files.readString(file.toPath());
                    List<Document> documents = new ArrayList<>();
                    int xmlStart = content.indexOf("<?xml");

                    if (xmlStart == -1) {
                        Document doc = builder.parse(new File(file.getAbsolutePath()));
                        doc.getDocumentElement().normalize();
                        documents.add(doc);
                    } else {
                        while (xmlStart != -1) {
                            int nextXmlStart = content.indexOf("<?xml", xmlStart + 5);
                            String segment = nextXmlStart == -1 ? content.substring(xmlStart) : content.substring(xmlStart, nextXmlStart);
                            Document doc = builder.parse(new ByteArrayInputStream(segment.getBytes(StandardCharsets.UTF_8)));
                            doc.getDocumentElement().normalize();
                            documents.add(doc);
                            xmlStart = nextXmlStart;
                        }
                    }


                    boolean isCombinedFile = documents.size() > 1;
                    if (isCombinedFile) log.warn("Combined XML file encountered!");

                    for (Document document : documents) {

                        NostroStmtFileReaderResult result = readXml(
                                document, glIdFromStmtAcMap, file.getName(), reconDate,
                                file.toPath(), filesToMove, minOpBalanceStmtNum, maxClBalanceStmtNum,
                                sqNumbers, stmtNumbers, fileTransactionsByGl
                        );

                        checkIfIsFirstOrLastSequence(accountClosingBalances, accountOpeningBalances, result);


                    }

                }

            }

        }

        //Add file txs to the combined txs map (use .put() to replace existing txs for a particular gl - in case both MT940 & MT950 are present for that gl)
        transactionsByGl.putAll(fileTransactionsByGl);

        //Add sqNumbers and stmtNumbers to respective maps by replacing the account mapping if already present
        fileSqNumbers.putAll(sqNumbers);
        fileStmtNumbers.putAll(stmtNumbers);

        //Dump files in The right folders
        dumpMTFilesCorrectly(reconDate, filesToMove, new HashSet<>(glIdFromStmtAcMap.values()));

    }

    private void checkIfIsFirstOrLastSequence(
            Map<Long, Double> accountClosingBalances,
            Map<Long, Double> accountOpeningBalances,
            NostroStmtFileReaderResult result
    ) {
        if (!Objects.isNull(result)) {
            boolean isLastFile = result.isLastFile();
            boolean isFirstFile = result.isFirstFile();

            if (isLastFile) {
                accountClosingBalances.put(
                        result.glId(),
                        result.clBal()
                                .setScale(2, RoundingMode.HALF_UP)
                                .doubleValue()
                );
            }

            if (isFirstFile) {
                accountOpeningBalances.put(
                        result.glId(),
                        result.opBal()
                                .setScale(2, RoundingMode.HALF_UP)
                                .doubleValue()
                );
            }
        }
    }

    public NostroStmtFileReaderResult mt940Processor(
            MtSwiftMessage message,
            Map<String, Long> glIdFromStmtAcMap,
            String filename,
            String reconDateString,
            Path sourcePath,
            Map<String, Path> filesToMove,
            Map<String, Map<Integer, List<String>>> MTSqNumbers,
            Map<String, Map<Integer, List<String>>> MTStmtNumbers,
            Map<Long, List<TransactionRecord>> fileTransactionsByGl
    ) throws ParseException {

        List<TransactionRecord> fileData = new ArrayList<>();

        boolean isLastFile = false;
        boolean isFirstFile = false;
        boolean has60F = false;
        boolean has62F = false;
        boolean fileIsForTheGivenReconDate = true;

        MT940 mt = MT940.parse(message);

        SimpleDateFormat inputFormat = new SimpleDateFormat("yyMMdd");
        SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd");

        Date reconDate = dateFormat.parse(reconDateString);


        //Account Number
        String statementAccount;

        boolean hasNoField25 = false;
        if (mt.getField25() != null && mt.getField25().getAccount() != null){
            String initialAccount = mt.getField25().getAccount();

//            if (initialAccount.contains("/")){
//                statementAccount = initialAccount.split("/")[1].replace(".", "");
//            } else {
//                statementAccount = initialAccount.replace(".", "");
//            }
            statementAccount = initialAccount.replace(".", "");

        } else {
            statementAccount = mt.getField20().getValue().replace(".", "");
            hasNoField25 = true;

        }
        statementAccount = statementAccount.trim();


        //MT Date Validation
        if (mt.getField62M() != null) {
            if (mt.getField62M().getDate() != null) {
                String fileDateString = mt.getField62M().getDate();
                Date fileDate = inputFormat.parse(fileDateString);

                fileIsForTheGivenReconDate = checkIfFileIsForTheGivenReconDate(
                        filename, reconDate, sourcePath, fileDate, dateFormat.format(fileDate),
                        fileIsForTheGivenReconDate, filesToMove, glIdFromStmtAcMap.get(statementAccount)
                );

            }

        } else if (mt.getField62F() != null) {
            if (mt.getField62F().getDate() != null) {
                String fileDateString = mt.getField62F().getDate();
                Date fileDate = inputFormat.parse(fileDateString);

                fileIsForTheGivenReconDate = checkIfFileIsForTheGivenReconDate(
                        filename, reconDate, sourcePath, fileDate, dateFormat.format(fileDate),
                        fileIsForTheGivenReconDate, filesToMove, glIdFromStmtAcMap.get(statementAccount)
                );

            }

        } else {
            log.error("FIELD 62 (Closing Balance) NOT PRESENT IN THE MT!!");
        }


        BigDecimal startingBalance = BigDecimal.ZERO;
        BigDecimal closingBalance = BigDecimal.ZERO;

        if (fileIsForTheGivenReconDate) {

            if (glIdFromStmtAcMap.containsKey(statementAccount)) {
                if (hasNoField25) log.error("FIELD 25 (Account Number) NOT PRESENT IN THE MT!!");

                Long glId = glIdFromStmtAcMap.get(statementAccount);

                String opBalTranType;
                String clBalTranType;

                if (mt.getField60M() != null) {
                    startingBalance = new BigDecimal(mt.getField60M().getAmount().replace(".", "").replace(",", ".").trim());

                    opBalTranType = mt.getField60M().getDCMark().trim();

                } else {
                    startingBalance = new BigDecimal(mt.getField60F().getAmount().replace(".", "").replace(",", ".").trim());

                    opBalTranType = mt.getField60F().getDCMark().trim();

                    has60F = true;
                }

                if (mt.getField62M() != null) {
                    closingBalance = new BigDecimal(mt.getField62M().getAmount().replace(".", "").replace(",", ".").trim());

                    clBalTranType = mt.getField62M().getDCMark().trim();

                } else {
                    closingBalance = new BigDecimal(mt.getField62F().getAmount().replace(".", "").replace(",", ".").trim());

                    clBalTranType = mt.getField62F().getDCMark().trim();

                    has62F = true;

                }

                if (opBalTranType.equalsIgnoreCase("D")) startingBalance = startingBalance.negate();
                if (clBalTranType.equalsIgnoreCase("D")) closingBalance = closingBalance.negate();


                Tag start = mt.getSwiftMessage().getBlock4().getTagByNumber(60);
                Tag end = mt.getSwiftMessage().getBlock4().getTagByNumber(62);
                SwiftTagListBlock loop = mt.getSwiftMessage().getBlock4().getSubBlock(start, end);

                for (int i = 0; i < loop.size(); i++) {
                    Tag t = loop.getTag(i);
                    if (t.getName().equals("61")) {
                        Field61 tx = (Field61) t.asField();

                        TransactionRecord transaction = new TransactionRecord();

                        transaction.setColumnF(filename); //Filename
                        transaction.setColumnG(mt.getMessageType()); //Message Type
                        transaction.setColumnH(mt.getField20().getValue().trim()); //File Ref
                        transaction.setStatementAccount(statementAccount);


                        StringBuilder amount;
                        String refForAccountOwner;

                        if ((tx.getComponent8().startsWith(".") || tx.getComponent8().startsWith(",")) && !tx.getComponent6().matches(".*[^0-9,.].*") && !tx.getComponent7().matches(".*[^0-9,.].*")) {
                            //Component 8 is Ideally Supposed to be Reference For The Account Owner, but in this Case, it's NOT
                            amount = new StringBuilder(tx.getComponent(Field61.AMOUNT).replace(".", "").replace(",", ".") +
                                    tx.getComponent6().replace(".", "").replace(",", ".") +
                                    tx.getComponent7().replace(".", "").replace(",", ".") +
                                    tx.getComponent8().substring(0, tx.getComponent8().indexOf(",") + 1).replace(".", "").replace(",", "."));

                            int afterCommaIndex = tx.getComponent8().indexOf(",") + 1;

                            //Get the Remaining (Decimal Part) of the Amount from Component 8
                            while (Character.isDigit(tx.getComponent8().charAt(afterCommaIndex))) {
                                amount.append(tx.getComponent8().charAt(afterCommaIndex));
                                afterCommaIndex++;
                            }

                            //Skip the 4 letters that come before Reference For The Account Owner (Just After Amount)
                            refForAccountOwner = tx.getComponent8().substring(afterCommaIndex + 4);

                        } else {
                            amount = new StringBuilder(tx.getComponent(Field61.AMOUNT).replace(".", "").replace(",", "."));
                            refForAccountOwner = tx.getReferenceForTheAccountOwner();
                        }

                        transaction.setTranAmount(new BigDecimal(amount.toString().trim()));


                        String refForAccountServicingInstitution = tx.getReferenceOfTheAccountServicingInstitution();
                        if (refForAccountServicingInstitution != null){
                            refForAccountServicingInstitution = refForAccountServicingInstitution.trim();

                            //Check if refForAccountOwner Only Contains Alphabetical Characters while refForAccountServicingInstitution Doesn't
                            Pattern pattern = Pattern.compile("[A-Za-z\\s]+");
                            Matcher matcher = pattern.matcher(refForAccountOwner.trim());
                            Matcher matcher2 = pattern.matcher(refForAccountServicingInstitution);
                            if (matcher.matches() && !matcher2.matches()) {
                                transaction.setRrn(refForAccountServicingInstitution);
                            } else {
                                transaction.setRrn(refForAccountOwner.trim());
                            }

                        } else {
                            transaction.setRrn(refForAccountOwner.trim());
                        }


                        transaction.setTranType(
                                tx.getDebitCreditMark().equalsIgnoreCase("RC") ? "D" :
                                        tx.getDebitCreditMark().equalsIgnoreCase("RD") ? "C" :
                                                tx.getDebitCreditMark()
                        );
                        transaction.setColumnI(mt.getSender()); //Sender
                        transaction.setColumnJ(mt.getReceiver()); //Receiver
                        transaction.setColumnK(tx.getSupplementaryDetails()); //Supplementary Details
                        transaction.setColumnL(refForAccountServicingInstitution); //Servicing Institution
                        transaction.setRefNum(refForAccountOwner.trim());
                        transaction.setTranRemarks(refForAccountServicingInstitution);

                        String strValueDate = tx.getValueDate().trim();
                        Date valueDate = inputFormat.parse(strValueDate);
                        transaction.setValueDate(dateFormat.format(valueDate));

                        BigDecimal sqNo = BigDecimal.ONE;
                        if (mt.getField28C().getSequenceNumber() == null) {
                            log.warn("Sequence number is NULL! Defaulting to 1");

                        } else {
                            sqNo = new BigDecimal(mt.getField28C().getSequenceNumber().trim());

                        }

                        transaction.setColumnA(sqNo); //Sequence No.
                        transaction.setColumnB(
                                Objects.isNull(mt.getField28C().getStatementNumber())
                                        ? BigDecimal.ONE
                                        : new BigDecimal(mt.getField28C().getStatementNumber().trim())
                        ); //Stmt No.


                        /*
                         * look ahead for field 86
                         */
                        if (i + 1 < loop.size() && loop.getTag(i + 1).getName().equals("86")) {
                            transaction.setTranParticular(loop.getTag(i + 1).getValue());
                            i++;
                        }


                        fileData.add(transaction);

                    }

                }

                log.info("Number of transactions processed: {}", fileData.size());
                fileTransactionsByGl.computeIfAbsent(glId, k -> new ArrayList<>()).addAll(fileData);

                addToNestedMap(
                        MTSqNumbers,
                        statementAccount,
                        Objects.isNull(mt.getField28C().getSequenceNumber())
                                ? 1
                                : Integer.parseInt(mt.getField28C().getSequenceNumber().trim()),
                        filename
                );

                addToNestedMap(
                        MTStmtNumbers,
                        statementAccount,
                        Objects.isNull(mt.getField28C().getStatementNumber())
                                ? 1
                                : Integer.parseInt(mt.getField28C().getStatementNumber().trim()),
                        filename
                );


                if (has62F) isLastFile = true;
                if (has60F) isFirstFile = true;

            }

        }

        return new NostroStmtFileReaderResult(
                isLastFile, isFirstFile, glIdFromStmtAcMap.get(statementAccount),
                startingBalance, closingBalance
        );
    }

    public NostroStmtFileReaderResult mt950Processor(
            MtSwiftMessage message,
            Map<String, Long> glIdFromStmtAcMap,
            String filename,
            String reconDateString,
            Path sourcePath,
            Map<String, Path> filesToMove,
            Map<String, Map<Integer, List<String>>> MTSqNumbers,
            Map<String, Map<Integer, List<String>>> MTStmtNumbers,
            Map<Long, List<TransactionRecord>> fileTransactionsByGl,
            ModuleType moduleType
    ) throws ParseException {

        List<TransactionRecord> fileData = new ArrayList<>();

        boolean isLastFile = false;
        boolean isFirstFile = false;
        boolean has60F = false;
        boolean has62F = false;
        boolean fileIsForTheGivenReconDate = true;

        MT950 mt = MT950.parse(message);

        SimpleDateFormat inputFormat = new SimpleDateFormat("yyMMdd");
        SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd");

        Date reconDate = dateFormat.parse(reconDateString);


        //Account Number
        String statementAccount;

        boolean hasNoField25 = false;
        if (mt.getField25() != null && mt.getField25().getAccount() != null){
            String initialAccount = mt.getField25().getAccount();

//            if (initialAccount.contains("/")){
//                statementAccount = initialAccount.split("/")[1].replace(".", "");
//            } else {
//                statementAccount = initialAccount.replace(".", "");
//            }
            statementAccount = initialAccount.replace(".", "");

        } else {
            statementAccount = mt.getField20().getValue().replace(".", "");
            hasNoField25 = true;

        }
        statementAccount = statementAccount.trim();


        //MT Date Validation
        if (mt.getField62M() != null) {
            if (mt.getField62M().getDate() != null) {
                String fileDateString = mt.getField62M().getDate();
                Date fileDate = inputFormat.parse(fileDateString);

                fileIsForTheGivenReconDate = checkIfFileIsForTheGivenReconDate(
                        filename, reconDate, sourcePath, fileDate, dateFormat.format(fileDate),
                        fileIsForTheGivenReconDate, filesToMove, glIdFromStmtAcMap.get(statementAccount)
                );

            }

        } else if (mt.getField62F() != null) {
            if (mt.getField62F().getDate() != null) {
                String fileDateString = mt.getField62F().getDate();
                Date fileDate = inputFormat.parse(fileDateString);

                fileIsForTheGivenReconDate = checkIfFileIsForTheGivenReconDate(
                        filename, reconDate, sourcePath, fileDate, dateFormat.format(fileDate),
                        fileIsForTheGivenReconDate, filesToMove, glIdFromStmtAcMap.get(statementAccount)
                );

            }

        } else {
            log.error("FIELD 62 (Closing Balance) NOT PRESENT IN THE MT!!");
        }


        BigDecimal startingBalance = BigDecimal.ZERO;
        BigDecimal closingBalance = BigDecimal.ZERO;

        if (fileIsForTheGivenReconDate) {

            if (glIdFromStmtAcMap.containsKey(statementAccount)){
                if (hasNoField25) log.error("FIELD 25 (Account Number) NOT PRESENT IN THE MT!!");

                Long glId = glIdFromStmtAcMap.get(statementAccount);

                String opBalTranType;
                String clBalTranType;

                if (mt.getField60M() != null) {
                    startingBalance = new BigDecimal(mt.getField60M().getAmount().replace(".", "").replace(",", ".").trim());

                    opBalTranType = mt.getField60M().getDCMark().trim();

                } else {
                    startingBalance = new BigDecimal(mt.getField60F().getAmount().replace(".", "").replace(",", ".").trim());

                    opBalTranType = mt.getField60F().getDCMark().trim();

                    has60F = true;
                }

                if (mt.getField62M() != null) {
                    closingBalance = new BigDecimal(mt.getField62M().getAmount().replace(".", "").replace(",", ".").trim());

                    clBalTranType = mt.getField62M().getDCMark().trim();

                } else {
                    closingBalance = new BigDecimal(mt.getField62F().getAmount().replace(".", "").replace(",", ".").trim());

                    clBalTranType = mt.getField62F().getDCMark().trim();

                    has62F = true;

                }

                if (opBalTranType.equalsIgnoreCase("D")) startingBalance = startingBalance.negate();
                if (clBalTranType.equalsIgnoreCase("D")) closingBalance = closingBalance.negate();


                Tag start = mt.getSwiftMessage().getBlock4().getTagByNumber(60);
                Tag end = mt.getSwiftMessage().getBlock4().getTagByNumber(62);
                SwiftTagListBlock loop = mt.getSwiftMessage().getBlock4().getSubBlock(start, end);

                for (int i = 0; i < loop.size(); i++) {
                    Tag t = loop.getTag(i);
                    if (t.getName().equals("61")) {
                        Field61 tx = (Field61) t.asField();

                        TransactionRecord transaction = new TransactionRecord();

                        transaction.setColumnF(filename); //Filename
                        transaction.setColumnG(mt.getMessageType()); //Message Type
                        transaction.setColumnH(mt.getField20().getValue().trim()); //File Ref
                        transaction.setStatementAccount(statementAccount);


                        StringBuilder amount;
                        String refForAccountOwner;

                        if ((tx.getComponent8().startsWith(".") || tx.getComponent8().startsWith(",")) && !tx.getComponent6().matches(".*[^0-9,.].*") && !tx.getComponent7().matches(".*[^0-9,.].*")) {
                            //Component 8 is Ideally Supposed to be Reference For The Account Owner, but in this Case, it's NOT
                            amount = new StringBuilder(tx.getComponent(Field61.AMOUNT).replace(".", "").replace(",", ".") +
                                    tx.getComponent6().replace(".", "").replace(",", ".") +
                                    tx.getComponent7().replace(".", "").replace(",", ".") +
                                    tx.getComponent8().substring(0, tx.getComponent8().indexOf(",") + 1).replace(".", "").replace(",", "."));

                            int afterCommaIndex = tx.getComponent8().indexOf(",") + 1;

                            //Get the Remaining (Decimal Part) of the Amount from Component 8
                            while (Character.isDigit(tx.getComponent8().charAt(afterCommaIndex))) {
                                amount.append(tx.getComponent8().charAt(afterCommaIndex));
                                afterCommaIndex++;
                            }

                            //Skip the 4 letters that come before Reference For The Account Owner (Just After Amount)
                            refForAccountOwner = tx.getComponent8().substring(afterCommaIndex + 4);

                        } else {
                            amount = new StringBuilder(tx.getComponent(Field61.AMOUNT).replace(".", "").replace(",", "."));
                            refForAccountOwner = tx.getReferenceForTheAccountOwner();
                        }

                        transaction.setTranAmount(new BigDecimal(amount.toString().trim()));


                        String refForAccountServicingInstitution = tx.getReferenceOfTheAccountServicingInstitution();
                        if (refForAccountServicingInstitution != null){
                            refForAccountServicingInstitution = refForAccountServicingInstitution.trim();

                            //Check if refForAccountOwner Only Contains Alphabetical Characters while refForAccountServicingInstitution Doesn't
                            Pattern pattern = Pattern.compile("[A-Za-z\\s]+");
                            Matcher matcher = pattern.matcher(refForAccountOwner.trim());
                            Matcher matcher2 = pattern.matcher(refForAccountServicingInstitution);
                            if (matcher.matches() && !matcher2.matches()) {
                                transaction.setRrn(refForAccountServicingInstitution);
                            } else {
                                transaction.setRrn(refForAccountOwner.trim());
                            }

                        } else {
                            transaction.setRrn(refForAccountOwner.trim());
                        }


                        transaction.setTranType(
                                tx.getDebitCreditMark().equalsIgnoreCase("RC") ? "D" :
                                        tx.getDebitCreditMark().equalsIgnoreCase("RD") ? "C" :
                                                tx.getDebitCreditMark()
                        );
                        transaction.setColumnI(mt.getSender()); //Sender
                        transaction.setColumnJ(mt.getReceiver()); //Receiver
                        transaction.setColumnK(tx.getSupplementaryDetails()); //Supplementary Details
                        transaction.setColumnL(refForAccountServicingInstitution); //Servicing Institution
                        transaction.setRefNum(refForAccountOwner.trim());
                        transaction.setTranRemarks(refForAccountServicingInstitution);
                        transaction.setColumnM(tx.getIdentificationCode()); //Swift Message Type / Identification Code

                        String strValueDate = tx.getValueDate().trim();
                        Date valueDate = inputFormat.parse(strValueDate);
                        transaction.setValueDate(dateFormat.format(valueDate));

                        BigDecimal sqNo = BigDecimal.ONE;
                        if (mt.getField28C().getSequenceNumber() == null) {
                            log.warn("Sequence number is NULL! Defaulting to 1");

                        } else {
                            sqNo = new BigDecimal(mt.getField28C().getSequenceNumber().replaceFirst("^0+", "").trim());

                        }

                        transaction.setColumnA(sqNo); //Sequence No.
                        transaction.setColumnB(
                                Objects.isNull(mt.getField28C().getStatementNumber())
                                        ? BigDecimal.ONE
                                        : new BigDecimal(mt.getField28C().getStatementNumber().trim())
                        ); //Stmt No.


                        String supplementaryDetails = tx.getSupplementaryDetails();
                        
                        if (moduleType.getModuleName().toUpperCase().contains("BOU")) {
                            String[] sd = supplementaryDetails.split("\\s+");
                            String transaction_code;
                            if (sd.length == 2) {
                                String sd1 = sd[1];
                                transaction_code = sd1.replaceAll("\\d", "");
                            } else {
                                transaction_code = sd[0];

                            }
                            transaction.setColumnN(transaction_code); //Transaction Code
                            transaction.setTranParticular(tx.getSupplementaryDetails());

                        } else if (moduleType.getModuleName().toUpperCase().contains("CBK")
                                || moduleType.getModuleName().toUpperCase().contains("BOT")
                        ) {
                            String si;
                            if (supplementaryDetails != null) {
                                String[] spd = supplementaryDetails.split(" ");
                                if (spd.length == 2) {
                                    si = Arrays.stream(spd).filter(s -> !s.startsWith("EQ")).findFirst().orElse(null);
                                    if (spd[0].equalsIgnoreCase(spd[1])) {
                                        si = spd[0].trim();
                                    }
                                    transaction.setColumnL(si); //Servicing Institution
                                    transaction.setTranParticular(transaction.getColumnM() + " " + transaction.getColumnL()); //Swift Message Type + " " + Servicing Institution
                                }
                            } else {
                                transaction.setColumnK(tx.getComponent(Field61.REFERENCE_FOR_THE_ACCOUNT_OWNER));
                                si = transaction.getColumnL();
                                if (si == null) {
                                    transaction.setTranParticular(transaction.getColumnM());
                                } else {
                                    transaction.setTranParticular(transaction.getColumnM() + " " + transaction.getColumnL()); //Swift Message Type + " " + Servicing Institution
                                }
                            }

                        } else {
                            transaction.setTranParticular(supplementaryDetails);
                        }


                        /*
                         * look ahead for field 86
                         */
                        if (i + 1 < loop.size() && loop.getTag(i + 1).getName().equals("86")) {
                            transaction.setTranParticular(loop.getTag(i + 1).getValue());
                            i++;
                        }


                        fileData.add(transaction);

                    }

                }

                log.info("Number of transactions processed: {}", fileData.size());
                fileTransactionsByGl.computeIfAbsent(glId, k -> new ArrayList<>()).addAll(fileData);

                addToNestedMap(
                        MTSqNumbers,
                        statementAccount,
                        Objects.isNull(mt.getField28C().getSequenceNumber())
                                ? 1
                                : Integer.parseInt(mt.getField28C().getSequenceNumber().trim()),
                        filename
                );

                addToNestedMap(
                        MTStmtNumbers,
                        statementAccount,
                        Objects.isNull(mt.getField28C().getStatementNumber())
                                ? 1
                                : Integer.parseInt(mt.getField28C().getStatementNumber().trim()),
                        filename
                );


                if (has62F) isLastFile = true;
                if (has60F) isFirstFile = true;

            }

        }

        return new NostroStmtFileReaderResult(
                isLastFile, isFirstFile, glIdFromStmtAcMap.get(statementAccount),
                startingBalance, closingBalance
        );
    }

    public NostroStmtFileReaderResult mt300Processor(
            MtSwiftMessage message,
            String filename,
            Map<Long, List<TransactionRecord>> fileTransactionsByGl,
            Long glId,
            SourceType sourceType,
            String reconDateString,
            Path sourcePath,
            Map<String, Path> filesToMove
    ) throws ParseException {

        MT300 mt = MT300.parse(message);
        SimpleDateFormat inputFormat = new SimpleDateFormat("yyyyMMdd");
        SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd");

        // ---------------------------------------------------------
        // Determine SOURCE / DESTINATION via 87A
        // ---------------------------------------------------------
        String field87A = null;
        if (mt.getField87A() != null) {
            String comp3 = mt.getField87A().getComponent3();
            if (comp3 != null) {
                field87A = comp3.trim();
            }
        }

        boolean isOurConfirmation = field87A != null
                && field87A.toUpperCase().contains("FABLKENA");

        boolean sourceMatches =
                (Objects.equals(sourceType, SourceType.SOURCE) && isOurConfirmation)
                || (Objects.equals(sourceType, SourceType.DESTINATION) && !isOurConfirmation);

        if (!sourceMatches) {
            return new NostroStmtFileReaderResult(false, false, glId, BigDecimal.ZERO, BigDecimal.ZERO);
        }


    // ---------------------------------------------------------
        // Date validation & file moving (based on 30T)
        // ---------------------------------------------------------
        Date reconDate = dateFormat.parse(reconDateString);
        boolean fileIsForTheGivenReconDate = true;

        Field30T field30T = mt.getField30T();
        if (field30T != null && field30T.getDate() != null) {
            try {
                Date tradeDate = inputFormat.parse(field30T.getDate().trim());
                if (!dateFormat.format(tradeDate).equals(reconDateString)) {
                    fileIsForTheGivenReconDate = false;
                    // Add to filesToMove for relocation
                    String key = dateFormat.format(tradeDate) + "~" + filename + "~" + glId;
                    filesToMove.put(key, sourcePath);
                    log.info("MT300 file {} has trade date {}, not recon date {}. Will move and skip.",
                            filename, dateFormat.format(tradeDate), reconDateString);
                }
            } catch (ParseException e) {
                log.warn("Failed to parse 30T date in MT300 file {}: {}", filename, e.getMessage());
            }
        } else {
            log.warn("MT300 file {} has no 30T field; cannot validate trade date. Will process anyway.", filename);
        }

        if (!fileIsForTheGivenReconDate) {
            return new NostroStmtFileReaderResult(false, false, glId, BigDecimal.ZERO, BigDecimal.ZERO);
        }

       
        TransactionRecord transaction = new TransactionRecord();

        // ---------------------------------------------------------
        // TranType: SOURCE -> D, DESTINATION -> C
        // ---------------------------------------------------------
        transaction.setTranType(isOurConfirmation ? "D" : "C");

        // ---------------------------------------------------------
        // Basic File / Message Information
        // ---------------------------------------------------------
        transaction.setColumnF(filename);
        transaction.setColumnG(mt.getMessageType());

        // Field 20 – mandatory, but safe fallback
        if (mt.getField20() != null && mt.getField20().getValue() != null) {
            transaction.setColumnH(mt.getField20().getValue().trim());
        } else {
            log.warn("Field 20 (File Ref) missing in MT300 file: {}", filename);
            transaction.setColumnH("N/A");
        }

        transaction.setColumnI(mt.getSender());
        transaction.setColumnJ(mt.getReceiver());

        // Field 22A – optional
        if (mt.getField22A() != null && mt.getField22A().getValue() != null) {
            transaction.setColumnW(mt.getField22A().getValue().trim());
        } else {
            log.warn("Field 22A (Operation) missing in MT300 file: {}", filename);
        }

        // ---------------------------------------------------------
        // 82A / 87A – Party A/B BICs
        // ---------------------------------------------------------
        if (mt.getField82A() != null) {
            String bic = mt.getField82A().getComponent3();
            if (bic != null) {
                transaction.setTranParticular(normalizeBic(bic));
            } else {
                log.warn("Field 82A (Party A BIC) has null component3 in MT300 file: {}", filename);
            }
        } else {
            log.warn("Field 82A (Party A BIC) missing in MT300 file: {}", filename);
        }

        if (mt.getField87A() != null) {
            String bic = mt.getField87A().getComponent3();
            if (bic != null) {
                transaction.setTranParticular2(normalizeBic(bic));
            } else {
                log.warn("Field 87A (Party B BIC) has null component3 in MT300 file: {}", filename);
            }
        } else {
            log.warn("Field 87A (Party B BIC) missing in MT300 file: {}", filename);
        }

        // ---------------------------------------------------------
        // Currencies & Amounts
        // ---------------------------------------------------------
        Field32B field32B = mt.getField32B().getFirst();
        if (field32B != null) {
            if (field32B.getCurrency() != null) {
                transaction.setTransactionCurrency(field32B.getCurrency().trim());
            }
            transaction.setTranAmount(parseNumericString(field32B.getAmount()));
        } else {
            log.warn("Field 32B (Transaction Amount/Currency) missing in MT300 file: {}", filename);
        }

        Field33B field33B = mt.getField33B();
        if (field33B != null) {
            if (field33B.getCurrency() != null) {
                transaction.setRefCurrency(field33B.getCurrency().trim());
            }
            transaction.setFxAmount(parseNumericString(field33B.getAmount()));
        } else {
            log.warn("Field 33B (Forex Amount/Currency) missing in MT300 file: {}", filename);
        }

        // ---------------------------------------------------------
        // Exchange Rate - Field 36
        // ---------------------------------------------------------
        if (mt.getField36() != null) {
            transaction.setRate(parseNumericString(mt.getField36().getRate()));
        } else {
            log.warn("Field 36 (Exchange Rate) missing in MT300 file: {}", filename);
        }

        // ---------------------------------------------------------
        // Field 22C - Common Reference (fallback to 20)
        // ---------------------------------------------------------
        String refNum;
        Field22C field22C = mt.getField22C();
        if (field22C != null && field22C.getValue() != null && !field22C.getValue().isBlank()) {
            refNum = field22C.getValue().trim();
        } else {
            refNum = (mt.getField20() != null && mt.getField20().getValue() != null)
                    ? mt.getField20().getValue().trim()
                    : "N/A";
        }
        transaction.setRefNum(refNum);
        transaction.setRrn(refNum);

        // ---------------------------------------------------------
        // Transaction Date & Value Date
        // ---------------------------------------------------------
        if (field30T != null && field30T.getDate() != null) {
            try {
                Date tranDate = inputFormat.parse(field30T.getDate().trim());
                transaction.setTranDate(dateFormat.format(tranDate));
            } catch (ParseException e) {
                log.warn("Failed to parse Field 30T date in MT300 file: {}", filename, e);
            }
        } else {
            log.warn("Field 30T (Transaction Date) missing in MT300 file: {}", filename);
        }

        Field30V field30V = mt.getField30V();
        if (field30V != null && field30V.getDate() != null) {
            try {
                Date valueDate = inputFormat.parse(field30V.getDate().trim());
                transaction.setValueDate(dateFormat.format(valueDate));
            } catch (ParseException e) {
                log.warn("Failed to parse Field 30V date in MT300 file: {}", filename, e);
            }
        } else {
            log.warn("Field 30V (Value Date) missing in MT300 file: {}", filename);
        }

        // ---------------------------------------------------------
        // Field 57A – Receiving Agent BICs
        // ---------------------------------------------------------
        List<Field57A> fields57A = mt.getField57A();
        int idx = 0;
        for (Field57A f57 : fields57A) {
            if (f57 == null) continue;
            String bic = f57.getComponent3();
            if (bic != null && !bic.isBlank()) {
                bic = normalizeBic(bic);
                if (idx == 0) {
                    transaction.setTranRemarks(bic);
                } else if (idx == 1) {
                    transaction.setTranEventCode(bic);
                    break;
                }
                idx++;
            }
        }

        // ---------------------------------------------------------
        // Add transaction
        // ---------------------------------------------------------
        fileTransactionsByGl.computeIfAbsent(glId, k -> new ArrayList<>()).add(transaction);

        return new NostroStmtFileReaderResult(false, false, glId, BigDecimal.ZERO, BigDecimal.ZERO);
    }

    public NostroStmtFileReaderResult mt320Processor(
            MtSwiftMessage message,
            String filename,
            Map<Long, List<TransactionRecord>> fileTransactionsByGl,
            Long glId,
            SourceType sourceType,
            String reconDateString,
            Path sourcePath,
            Map<String, Path> filesToMove
    ) throws ParseException {

            MT320 mt = MT320.parse(message);
            SimpleDateFormat inputFormat = new SimpleDateFormat("yyyyMMdd");
            SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd");

            // ---------------------------------------------------------
            // Determine SOURCE / DESTINATION via 87A
            // ---------------------------------------------------------
            String field87A = null;
            if (mt.getField87A() != null) {
                String comp3 = mt.getField87A().getComponent3();
                if (comp3 != null) {
                    field87A = comp3.trim();
                }
            }

            boolean isOurConfirmation = field87A != null
                    && field87A.toUpperCase().contains("FABLKENA");

            boolean sourceMatches =
                    (Objects.equals(sourceType, SourceType.SOURCE) && isOurConfirmation)
                    || (Objects.equals(sourceType, SourceType.DESTINATION) && !isOurConfirmation);

            if (!sourceMatches) {
                return new NostroStmtFileReaderResult(false, false, glId, BigDecimal.ZERO, BigDecimal.ZERO);
            }

            // ---------------------------------------------------------
            // Date validation & file moving (based on 30T)
            // ---------------------------------------------------------
            Date reconDate = dateFormat.parse(reconDateString);
            boolean fileIsForTheGivenReconDate = true;

            Field30T field30T = mt.getField30T();
            if (field30T != null && field30T.getDate() != null) {
                try {
                    Date tradeDate = inputFormat.parse(field30T.getDate().trim());
                    if (!dateFormat.format(tradeDate).equals(reconDateString)) {
                        fileIsForTheGivenReconDate = false;
                        String key = dateFormat.format(tradeDate) + "~" + filename + "~" + glId;
                        filesToMove.put(key, sourcePath);
                        log.info("MT320 file {} has trade date {}, not recon date {}. Will move and skip.",
                                filename, dateFormat.format(tradeDate), reconDateString);
                    }
                } catch (ParseException e) {
                    log.warn("Failed to parse 30T date in MT320 file {}: {}", filename, e.getMessage());
                }
            } else {
                log.warn("MT320 file {} has no 30T field; cannot validate trade date. Will process anyway.", filename);
            }

            if (!fileIsForTheGivenReconDate) {
                return new NostroStmtFileReaderResult(false, false, glId, BigDecimal.ZERO, BigDecimal.ZERO);
            }       

            TransactionRecord transaction = new TransactionRecord();

            // ---------------------------------------------------------
            // Field 17R – Type of Operation (Lending / Borrowing)
            // ---------------------------------------------------------
            String field17R = null;
            if (mt.getField17R() != null && mt.getField17R().getValue() != null) {
                field17R = mt.getField17R().getValue().trim();
            }

            String description = "Borrowing"; // default
            if ("L".equals(field17R)) {
                description = "Lending";
            } else if (field17R != null && !field17R.isEmpty()) {
                log.info("MT320 file {} has 17R value '{}' – treating as Borrowing.", filename, field17R);
            } else {
                log.warn("Field 17R missing in MT320 file {} – defaulting to Borrowing.", filename);
            }
            transaction.setColumnN(description);

            // ---------------------------------------------------------
            // TranType: SOURCE -> D, DESTINATION -> C
            // ---------------------------------------------------------
            transaction.setTranType(isOurConfirmation ? "D" : "C");

            // ---------------------------------------------------------
            // Basic File / Message Information
            // ---------------------------------------------------------
            transaction.setColumnF(filename);
            transaction.setColumnG(mt.getMessageType());

            if (mt.getField20() != null && mt.getField20().getValue() != null) {
                transaction.setColumnH(mt.getField20().getValue().trim());
            } else {
                log.warn("Field 20 (File Ref) missing in MT320 file: {}", filename);
                transaction.setColumnH("N/A");
            }

            transaction.setColumnI(mt.getSender());
            transaction.setColumnJ(mt.getReceiver());

            if (mt.getField22A() != null && mt.getField22A().getValue() != null) {
                transaction.setColumnW(mt.getField22A().getValue().trim());
            } else {
                log.warn("Field 22A (Operation) missing in MT320 file: {}", filename);
            }

            // ---------------------------------------------------------
            // Currencies & Amounts
            // ---------------------------------------------------------
            Field32B field32B = mt.getField32B();
            if (field32B != null) {
                if (field32B.getCurrency() != null) {
                    transaction.setTransactionCurrency(field32B.getCurrency().trim());
                    transaction.setRefCurrency(field32B.getCurrency().trim());
                }
                transaction.setTranAmount(parseNumericString(field32B.getAmount()));
                transaction.setFxAmount(parseNumericString(field32B.getAmount()));
            } else {
                log.warn("Field 32B (Principal Amount/Currency) missing in MT320 file: {}", filename);
            }

            // Interest Amount / Currency - Field 34E
            Field34E field34E = mt.getField34E();
            if (field34E != null) {
                if (field34E.getCurrency() != null) {
                    transaction.setAccountCurrency(field34E.getCurrency().trim());
                }
                transaction.setFeeAmount(parseNumericString(field34E.getAmount()));
            } else {
                log.warn("Field 34E (Interest Amount/Currency) missing in MT320 file: {}", filename);
            }

            // ---------------------------------------------------------
            // Interest Rate - Field 37G
            // ---------------------------------------------------------
            if (mt.getField37G() != null) {
                transaction.setRate(parseNumericString(mt.getField37G().getRate()));
            } else {
                log.warn("Field 37G (Interest Rate) missing in MT320 file: {}", filename);
            }

            // ---------------------------------------------------------
            // Reference Number / RRN
            // ---------------------------------------------------------
            String refNum;
            Field22C field22C = mt.getField22C();
            if (field22C != null && field22C.getValue() != null && !field22C.getValue().isBlank()) {
                refNum = field22C.getValue().trim();
            } else {
                refNum = (mt.getField20() != null && mt.getField20().getValue() != null)
                        ? mt.getField20().getValue().trim()
                        : "N/A";
            }
            transaction.setRefNum(refNum);
            transaction.setRrn(refNum);

            // ---------------------------------------------------------
            // Dates
            // ---------------------------------------------------------
            // 30T – Transaction Date
            if (field30T != null && field30T.getDate() != null) {
                try {
                    Date tranDate = inputFormat.parse(field30T.getDate().trim());
                    transaction.setTranDate(dateFormat.format(tranDate));
                } catch (ParseException e) {
                    log.warn("Failed to parse Field 30T date in MT320 file: {}", filename, e);
                }
            } else {
                log.warn("Field 30T (Transaction Date) missing in MT320 file: {}", filename);
            }

            // 30V – Value Date
            Field30V field30V = mt.getField30V();
            if (field30V != null && field30V.getDate() != null) {
                try {
                    Date valueDate = inputFormat.parse(field30V.getDate().trim());
                    transaction.setValueDate(dateFormat.format(valueDate));
                } catch (ParseException e) {
                    log.warn("Failed to parse Field 30V date in MT320 file: {}", filename, e);
                }
            } else {
                log.warn("Field 30V (Value Date) missing in MT320 file: {}", filename);
            }

            // 30P – Maturity Date
            Field30P field30P = mt.getField30P();
            if (field30P != null && field30P.getDate() != null) {
                try {
                    Date maturityDate = inputFormat.parse(field30P.getDate().trim());
                    transaction.setColumnX(dateFormat.format(maturityDate));
                } catch (ParseException e) {
                    log.warn("Failed to parse Field 30P date in MT320 file: {}", filename, e);
                }
            } else {
                log.warn("Field 30P (Maturity Date) missing in MT320 file: {}", filename);
            }

            // 30X – Next Interest Due Date
            Field30X field30X = mt.getField30X();
            if (field30X != null && field30X.getDate() != null) {
                try {
                    Date nextInterestDueDate = inputFormat.parse(field30X.getDate().trim());
                    transaction.setColumnY(dateFormat.format(nextInterestDueDate));
                } catch (ParseException e) {
                    log.warn("Failed to parse Field 30X date in MT320 file: {}", filename, e);
                }
            } else {
                log.warn("Field 30X (Next Interest Due Date) missing in MT320 file: {}", filename);
            }

            // ---------------------------------------------------------
            // Party A / Party B BICs
            // ---------------------------------------------------------
            if (mt.getField82A() != null) {
                String bic = mt.getField82A().getComponent3();
                if (bic != null) {
                    transaction.setTranParticular(normalizeBic(bic));
                } else {
                    log.warn("Field 82A (Party A BIC) has null component3 in MT320 file: {}", filename);
                }
            } else {
                log.warn("Field 82A (Party A BIC) missing in MT320 file: {}", filename);
            }

            if (mt.getField87A() != null) {
                String bic = mt.getField87A().getComponent3();
                if (bic != null) {
                    transaction.setTranParticular2(normalizeBic(bic));
                } else {
                    log.warn("Field 87A (Party B BIC) has null component3 in MT320 file: {}", filename);
                }
            } else {
                log.warn("Field 87A (Party B BIC) missing in MT320 file: {}", filename);
            }

            // ---------------------------------------------------------
            // Receiving Agent BICs - Field 57A
            // ---------------------------------------------------------
            List<Field57A> fields57A = mt.getField57A();
            int idx = 0;
            for (Field57A f57 : fields57A) {
                if (f57 == null) continue;
                String bic = f57.getComponent3();
                if (bic != null && !bic.isBlank()) {
                    bic = normalizeBic(bic);
                    if (idx == 0) {
                        transaction.setTranRemarks(bic);
                    } else if (idx == 1) {
                        transaction.setTranEventCode(bic);
                        break;
                    }
                    idx++;
                }
            }

            // ---------------------------------------------------------
            // Day Count Fraction - Field 14D
            // ---------------------------------------------------------
            if (mt.getField14D() != null && mt.getField14D().getDayCountFraction() != null) {
                transaction.setColumnZ(mt.getField14D().getDayCountFraction().trim());
            } else {
                log.warn("Field 14D (Day Count Fraction) missing or has null value in MT320 file: {}", filename);
            }

            // ---------------------------------------------------------
            // Beneficiary Institution BIC - Field 58A
            // ---------------------------------------------------------
            mt.getField58A()
                .stream()
                .findFirst()
                .ifPresent(field58A -> {
                    if (field58A != null) {
                        String bic = field58A.getComponent3();
                        if (bic != null && !bic.isBlank()) {
                            transaction.setConsumerId(normalizeBic(bic));
                    }
                }
            });

            // ---------------------------------------------------------
            // Add transaction to GL
            // ---------------------------------------------------------
            fileTransactionsByGl
                    .computeIfAbsent(glId, k -> new ArrayList<>())
                    .add(transaction);

            return new NostroStmtFileReaderResult(false, false, glId, BigDecimal.ZERO, BigDecimal.ZERO);
    }

    public NostroStmtFileReaderResult readXml(
            Document document,
            Map<String, Long> glIdFromStmtAcMap,
            String fileName,
            String reconDateString,
            Path sourcePath,
            Map<String, Path> filesToMove,
            Map<String, BigDecimal> minOpBalanceStmtNum,
            Map<String, BigDecimal> maxClBalanceStmtNum,
            Map<String, Map<Integer, List<String>>> MTSqNumbers,
            Map<String, Map<Integer, List<String>>> MTStmtNumbers,
            Map<Long, List<TransactionRecord>> fileTransactionsByGl
    ) throws ParseException {

        List<TransactionRecord> fileData = new ArrayList<>();

        boolean isLastFile = false;
        boolean isFirstFile = false;
        boolean fileIsForTheGivenReconDate = true;

        SimpleDateFormat inputFormat1 = new SimpleDateFormat("yyyy-MM-dd");
        SimpleDateFormat inputFormat2 = new SimpleDateFormat("yyyyMMdd");
        SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd");

        Date reconDate = dateFormat.parse(reconDateString);

        //balances
        BigDecimal openingBalanceAmt = BigDecimal.ZERO;
        BigDecimal closingBalanceAmt = BigDecimal.ZERO;
        Element appHdrElement = (Element) document.getElementsByTagName("AppHdr").item(0);

        //account number
        String accountNumber = "";


        //<BkToCstmrStmt> ===> <GrpHdr> & <Stmt> ELEMENTS
        Element bkToCstmrStmtElement = (Element) document.getElementsByTagName("BkToCstmrStmt").item(0);

        if (bkToCstmrStmtElement == null) {
            log.error("Skipping this file because there's no <BkToCstmrStmt> element...");

        } else {

            Element grpHdrElement = (Element) bkToCstmrStmtElement.getElementsByTagName("GrpHdr").item(0);
            Element msgIdElement = (Element) grpHdrElement.getElementsByTagName("MsgId").item(0);

            Element stmtElement = (Element) bkToCstmrStmtElement.getElementsByTagName("Stmt").item(0);


            //FILE DATE VALIDATION

            //accountNumber
            Element acctElement = (Element) stmtElement.getElementsByTagName("Acct").item(0);
            Element acctIdElement = (Element) acctElement.getElementsByTagName("Id").item(0);
            Element acctIdOthrElement = (Element) acctIdElement.getElementsByTagName("Othr").item(0);
            Element acctIdOthrIdElement = (Element) acctIdOthrElement.getElementsByTagName("Id").item(0);
            accountNumber = acctIdOthrIdElement.getTextContent().split("-")[0];

            if (accountNumber.contains("/")){
                accountNumber = accountNumber.split("/")[1].replace(".", "");
            } else {
                accountNumber = accountNumber.replace(".", "");
            }

            accountNumber = accountNumber.replaceAll("\\s", "");

            //statement date
            String statementDate;
            String fileDateString = "";

            if (msgIdElement != null) {
                Pattern p = Pattern.compile("^[a-zA-Z]*(\\d{8,}).*$");
                Matcher m = p.matcher(msgIdElement.getTextContent().trim());

                if (m.matches()) {
                    statementDate = m.group(1).substring(0, 8);
                    try {
                        fileDateString = dateFormat.format(inputFormat2.parse(statementDate));
                    } catch (ParseException e) {
                        log.error("Error when parsing date ({}) from msgIdElement element (expected format is yyyyMMdd): {}", statementDate, e.getLocalizedMessage(), e);
                    }
                }
            }

            if (fileDateString.isBlank()) {
                log.info("Date retrieved from GrpHdr->CreDtTm field (fallback mechanism)");
                Element CreDtTmElement = (Element) grpHdrElement.getElementsByTagName("CreDtTm").item(0);
                statementDate = CreDtTmElement.getTextContent().split("T")[0];
                fileDateString = dateFormat.format(inputFormat1.parse(statementDate));
            }

            fileIsForTheGivenReconDate = checkIfFileIsForTheGivenReconDate(
                    fileName, reconDate, sourcePath, dateFormat.parse(fileDateString),
                    fileDateString, fileIsForTheGivenReconDate, filesToMove, glIdFromStmtAcMap.get(accountNumber)
            );


            if (fileIsForTheGivenReconDate) {

                if (glIdFromStmtAcMap.containsKey(accountNumber)) {

                    Long glId = glIdFromStmtAcMap.get(accountNumber);

                    //openingBal
                    Element opnBalElement = (Element) stmtElement.getElementsByTagName("Bal").item(0);
                    Element opnBalAmtElement = (Element) opnBalElement.getElementsByTagName("Amt").item(0);
                    openingBalanceAmt = new BigDecimal(opnBalAmtElement.getTextContent().replace(",", ".").trim());
                    Element opnBalTranTypeElement = (Element) opnBalElement.getElementsByTagName("CdtDbtInd").item(0);
                    String openingBalanceTranType = opnBalTranTypeElement.getTextContent().trim();

                    if (openingBalanceTranType.equalsIgnoreCase("DBIT")) openingBalanceAmt = openingBalanceAmt.negate();

                    //closingBal
                    Element clBalElement = (Element) stmtElement.getElementsByTagName("Bal").item(1);
                    Element clBalAmtElement = (Element) clBalElement.getElementsByTagName("Amt").item(0);
                    closingBalanceAmt = new BigDecimal(clBalAmtElement.getTextContent().replace(",", ".").trim());
                    Element clBalTranTypeElement = (Element) clBalElement.getElementsByTagName("CdtDbtInd").item(0);
                    String closingBalanceTranType = clBalTranTypeElement.getTextContent().trim();

                    if (closingBalanceTranType.equalsIgnoreCase("DBIT")) closingBalanceAmt = closingBalanceAmt.negate();


                    //messageType
                    Element msgDefIdrElement = (Element) appHdrElement.getElementsByTagName("MsgDefIdr").item(0);
                    String messageType = msgDefIdrElement.getTextContent();

                    //sender
                    Element frElement = (Element) appHdrElement.getElementsByTagName("Fr").item(0);
                    Element frFIIdElement = (Element) frElement.getElementsByTagName("FIId").item(0);
                    Element frFIIdFinInstnIdElement = (Element) frFIIdElement.getElementsByTagName("FinInstnId").item(0);
                    Element frFIIdFinInstnIdBICFIElement = (Element) frFIIdFinInstnIdElement.getElementsByTagName("BICFI").item(0);
                    String sender = frFIIdFinInstnIdBICFIElement.getTextContent();

                    //receiver
                    Element toElement = (Element) appHdrElement.getElementsByTagName("To").item(0);
                    Element toFIIdElement = (Element) toElement.getElementsByTagName("FIId").item(0);
                    Element toFIIdFinInstnIdElement = (Element) toFIIdElement.getElementsByTagName("FinInstnId").item(0);
                    Element toFIIdFinInstnIdBICFIElement = (Element) toFIIdFinInstnIdElement.getElementsByTagName("BICFI").item(0);
                    String receiver = toFIIdFinInstnIdBICFIElement.getTextContent();



                    //transactionRef
                    String transactionRef = msgIdElement != null ? msgIdElement.getTextContent().trim() : "Not Provided";

                    //stmtNumber
                    Element elctrncSeqNbElement = (Element) stmtElement.getElementsByTagName("ElctrncSeqNb").item(0);
                    BigDecimal stmtNumber = BigDecimal.ONE;

                    if (elctrncSeqNbElement != null) {
                        stmtNumber = new BigDecimal(elctrncSeqNbElement.getTextContent().trim());

                    } else {
                        Element idElement = (Element) stmtElement.getElementsByTagName("Id").item(0);
                        String idElementTextContent = idElement.getTextContent();

                        Pattern pattern = Pattern.compile("\\d+");
                        Matcher matcher = pattern.matcher(idElementTextContent);
                        String lastDigitGroup = null;

                        while (matcher.find()) lastDigitGroup = matcher.group();

                        if (lastDigitGroup != null) stmtNumber = new BigDecimal(lastDigitGroup.trim());
                    }

                    addToNestedMap(MTStmtNumbers, accountNumber, stmtNumber.intValueExact(), fileName);

                    //seqNumber
                    Element stmtPgntnElement = (Element) stmtElement.getElementsByTagName("StmtPgntn").item(0);
                    Element stmtPgntnPgNbElement = (Element) stmtPgntnElement.getElementsByTagName("PgNb").item(0);
                    BigDecimal seqNumber = new BigDecimal(stmtPgntnPgNbElement.getTextContent().replaceFirst("^0+", "").trim());
                    addToNestedMap(MTSqNumbers, accountNumber, seqNumber.intValueExact(), fileName);

                    Element stmtPgntnLastPgIndElement = (Element) stmtPgntnElement.getElementsByTagName("LastPgInd").item(0);


                    if (Boolean.parseBoolean(stmtPgntnLastPgIndElement.getTextContent().trim())) { //if we have files with multiple stmt numbers (ideally we should only have one stmt no)
                        maxClBalanceStmtNum.merge(
                                accountNumber,
                                stmtNumber,
                                (existing, current) -> existing.compareTo(current) >= 0 ? existing : current
                        );

                        if (maxClBalanceStmtNum.get(accountNumber).compareTo(stmtNumber) == 0)
                            isLastFile = true;
                    }

                    if (seqNumber.compareTo(BigDecimal.ONE) == 0) { //if we have files with multiple stmt numbers (ideally we should only have one stmt no)
                        minOpBalanceStmtNum.merge(
                                accountNumber,
                                stmtNumber,
                                (existing, current) -> existing.compareTo(current) <= 0 ? existing : current
                        );

                        if (minOpBalanceStmtNum.get(accountNumber).compareTo(stmtNumber) == 0)
                            isFirstFile = true;
                    }



                    //INITIALIZE TRANSACTIONS


                    NodeList stmtNtryNodeList = stmtElement.getElementsByTagName("Ntry");

                    if (stmtNtryNodeList.getLength() > 0) {

                        for (int i = 0; i < stmtNtryNodeList.getLength(); i++) {
                            Element ntryElement = (Element) stmtNtryNodeList.item(i);


                            //TRANSACTION DETAILS

                            if (!Objects.isNull(ntryElement)) {


                                TransactionRecord transaction = new TransactionRecord();
                                transaction.setColumnF(fileName); //Filename
                                transaction.setColumnG(messageType); //Message Type
                                transaction.setColumnH(transactionRef); //File Ref
                                transaction.setColumnI(sender); //Sender
                                transaction.setColumnJ(receiver); //Receiver
                                transaction.setColumnA(seqNumber); //Sequence No.
                                transaction.setColumnB(stmtNumber); //Stmt No.
                                transaction.setStatementAccount(accountNumber);


                                Element ntryDtlsElement = (Element) ntryElement.getElementsByTagName("NtryDtls").item(0);
                                Element ntryDtlsTxDtlsElement = (Element) ntryDtlsElement.getElementsByTagName("TxDtls").item(0);
                                Element ntryDtlsTxDtlsRefsElement = (Element) ntryDtlsTxDtlsElement.getElementsByTagName("Refs").item(0);


                                //valueDate
                                Element valDtElement = (Element) ntryElement.getElementsByTagName("ValDt").item(0);
                                Element valDtDtElement = (Element) valDtElement.getElementsByTagName("Dt").item(0);
                                String valueDate = valDtDtElement.getTextContent().trim();
                                transaction.setValueDate(valueDate);

                                //tranType
                                Element cdtDbtIndElement = (Element) ntryElement.getElementsByTagName("CdtDbtInd").item(0);
                                String tranType = Objects.equals("DBIT", cdtDbtIndElement.getTextContent().trim()) ? "D" : "C";

                                transaction.setTranType(tranType);

                                //amount
                                Element amtElement = (Element) ntryElement.getElementsByTagName("Amt").item(0);
                                BigDecimal amount = new BigDecimal(amtElement.getTextContent().trim());

                                transaction.setTranAmount(amount);

                                //swiftMessageType
                                Element bkTxCdElement = (Element) ntryElement.getElementsByTagName("BkTxCd").item(0);
                                Element bkTxCdPrtryElement = (Element) bkTxCdElement.getElementsByTagName("Prtry").item(0);
                                Element bkTxCdPrtryCdElement = (Element) bkTxCdPrtryElement.getElementsByTagName("Cd").item(0);
                                String swiftMessageType = bkTxCdPrtryCdElement.getTextContent();

                                transaction.setColumnM(swiftMessageType); //Swift Message Type / Identification Code

                                //refForAccOwner
                                String refForAccOwner;

                                Element ntryDtlsBtchElement = (Element) ntryDtlsElement.getElementsByTagName("Btch").item(0);
                                if (ntryDtlsBtchElement != null) {
                                    Element ntryDtlsBtchMsgIdElement = (Element) ntryDtlsBtchElement.getElementsByTagName("MsgId").item(0);
                                    refForAccOwner = ntryDtlsBtchMsgIdElement.getTextContent();

                                } else {
                                    Element ntryDtlsTxDtlsRefsInstrIdElement = (Element) ntryDtlsTxDtlsRefsElement.getElementsByTagName("InstrId").item(0);
                                    refForAccOwner = ntryDtlsTxDtlsRefsInstrIdElement.getTextContent();

                                }

                                //servicingInstitution
                                String servicingInstitution = "";

                                Element ntryDtlsTxDtlsRefsAcctSvcrRefElement = (Element) ntryDtlsTxDtlsRefsElement.getElementsByTagName("AcctSvcrRef").item(0);

                                if (ntryDtlsTxDtlsRefsAcctSvcrRefElement != null) {
                                    servicingInstitution = ntryDtlsTxDtlsRefsAcctSvcrRefElement.getTextContent();

                                } else {
                                    Element ntryDtlsTxDtlsRltdPtiesElement = (Element) ntryDtlsTxDtlsElement.getElementsByTagName("RltdPties").item(0);

                                    if (ntryDtlsTxDtlsRltdPtiesElement != null) {

                                        Element ntryDtlsTxDtlsRltdPtiesInitgPtyOrDbtrOrCdtrElement = getElementFromTwoPossibleElements(ntryDtlsTxDtlsRltdPtiesElement);

                                        if (ntryDtlsTxDtlsRltdPtiesInitgPtyOrDbtrOrCdtrElement != null) {
                                            Element ntryDtlsTxDtlsRltdPtiesInitgPtyOrDbtrOrCdtrAgtElement = (Element) ntryDtlsTxDtlsRltdPtiesInitgPtyOrDbtrOrCdtrElement.getElementsByTagName("Agt").item(0);
                                            Element ntryDtlsTxDtlsRltdPtiesInitgPtyOrDbtrOrCdtrAgtFinInstnIdElement = (Element) ntryDtlsTxDtlsRltdPtiesInitgPtyOrDbtrOrCdtrAgtElement.getElementsByTagName("FinInstnId").item(0);
                                            Element ntryDtlsTxDtlsRltdPtiesInitgPtyOrDbtrOrCdtrAgtFinInstnIdBICFIElement = (Element) ntryDtlsTxDtlsRltdPtiesInitgPtyOrDbtrOrCdtrAgtFinInstnIdElement.getElementsByTagName("BICFI").item(0);
                                            servicingInstitution = ntryDtlsTxDtlsRltdPtiesInitgPtyOrDbtrOrCdtrAgtFinInstnIdBICFIElement.getTextContent();
                                        }

                                    }

                                }

                                transaction.setColumnL(servicingInstitution); //Servicing Institution
                                transaction.setRefNum(refForAccOwner.trim());
                                transaction.setTranRemarks(servicingInstitution.trim());

                                //For RRN, check if refForAccOwner Only Contains Alphabetical Characters while servicingInstitution Doesn't
                                Pattern pattern = Pattern.compile("[A-Za-z\\s]+");
                                Matcher matcher = pattern.matcher(refForAccOwner.trim());
                                Matcher matcher2 = pattern.matcher(servicingInstitution.trim());
                                if (matcher.matches() && !matcher2.matches()) {
                                    transaction.setRrn(servicingInstitution.trim());
                                } else {
                                    transaction.setRrn(refForAccOwner.trim());
                                }

                                //supplementaryDetails
                                String supplementaryDetailsInitialPart = "";

                                Element ntryDtlsTxDtlsRefsEndToEndIdElement = (Element) ntryDtlsTxDtlsRefsElement.getElementsByTagName("EndToEndId").item(0);
                                if (ntryDtlsTxDtlsRefsEndToEndIdElement != null) {
                                    String ntryDtlsTxDtlsRefsEndToEndIdElementTextContent = ntryDtlsTxDtlsRefsEndToEndIdElement.getTextContent();
                                    if (!ntryDtlsTxDtlsRefsEndToEndIdElementTextContent.replaceAll("\\s+", "").equalsIgnoreCase("NOTPROVIDED")
                                            && !ntryDtlsTxDtlsRefsEndToEndIdElementTextContent.trim().equalsIgnoreCase(refForAccOwner.trim())
                                    ) {
                                        supplementaryDetailsInitialPart =  ntryDtlsTxDtlsRefsEndToEndIdElementTextContent;
                                    }
                                }

                                Element ntryDtlsTxDtlsRefsInstrIdElement = (Element) ntryDtlsTxDtlsRefsElement.getElementsByTagName("InstrId").item(0);
                                String supplementaryDetails = getSupplementaryDetails(ntryDtlsTxDtlsRefsInstrIdElement, refForAccOwner, supplementaryDetailsInitialPart);

                                Element ntryDtlsTxDtlsRefsMsgIdElement = (Element) ntryDtlsTxDtlsRefsElement.getElementsByTagName("MsgId").item(0);
                                supplementaryDetails = getSupplementaryDetails2(ntryDtlsTxDtlsRefsMsgIdElement, refForAccOwner, supplementaryDetails);

                                NodeList ntryDtlsTxDtlsAddtlTxInfNodeList = ntryDtlsTxDtlsElement.getElementsByTagName("AddtlTxInf");
                                if (ntryDtlsTxDtlsAddtlTxInfNodeList.getLength() > 0) {
                                    Element ntryDtlsTxDtlsAddtlTxInfElement = (Element) ntryDtlsTxDtlsAddtlTxInfNodeList.item(0);
                                    supplementaryDetails = supplementaryDetails + " " + ntryDtlsTxDtlsAddtlTxInfElement.getTextContent();
                                }

                                transaction.setColumnK(supplementaryDetails.trim()); //Supplementary Details

                                //tranParticular
                                String tranParticular = swiftMessageType + " " + servicingInstitution;
                                transaction.setTranParticular(tranParticular);


                                fileData.add(transaction);

                            }

                        }

                        log.info("Number of transactions processed: {}", fileData.size());
                        fileTransactionsByGl.computeIfAbsent(glId, k -> new ArrayList<>()).addAll(fileData);

                    }

                }

            }

        }

        return new NostroStmtFileReaderResult(
                isLastFile, isFirstFile, glIdFromStmtAcMap.get(accountNumber),
                openingBalanceAmt, closingBalanceAmt
        );

    }

    @Nullable
    private static Element getElementFromTwoPossibleElements(Element ntryDtlsTxDtlsRltdPtiesElement) {
        Element ntryDtlsTxDtlsRltdPtiesInitgPtyOrDbtrOrCdtrElement = null;

        NodeList ntryDtlsTxDtlsRltdPtiesInitgPtyNodeList = ntryDtlsTxDtlsRltdPtiesElement.getElementsByTagName("InitgPty");
        NodeList ntryDtlsTxDtlsRltdPtiesDbtrNodeList = ntryDtlsTxDtlsRltdPtiesElement.getElementsByTagName("Dbtr");
        NodeList ntryDtlsTxDtlsRltdPtiesCdtrNodeList = ntryDtlsTxDtlsRltdPtiesElement.getElementsByTagName("Cdtr");

        if (ntryDtlsTxDtlsRltdPtiesInitgPtyNodeList.getLength() > 0) {
            ntryDtlsTxDtlsRltdPtiesInitgPtyOrDbtrOrCdtrElement = (Element) ntryDtlsTxDtlsRltdPtiesInitgPtyNodeList.item(0);

        } else if (ntryDtlsTxDtlsRltdPtiesDbtrNodeList.getLength() > 0) {
            ntryDtlsTxDtlsRltdPtiesInitgPtyOrDbtrOrCdtrElement = (Element) ntryDtlsTxDtlsRltdPtiesDbtrNodeList.item(0);

        } else if (ntryDtlsTxDtlsRltdPtiesCdtrNodeList.getLength() > 0) {
            ntryDtlsTxDtlsRltdPtiesInitgPtyOrDbtrOrCdtrElement = (Element) ntryDtlsTxDtlsRltdPtiesCdtrNodeList.item(0);
        }
        return ntryDtlsTxDtlsRltdPtiesInitgPtyOrDbtrOrCdtrElement;
    }

    private static String getSupplementaryDetails(Element ntryDtlsTxDtlsRefsInstrIdElement, String refForAccOwner, String supplementaryDetailsInitialPart) {
        String ntryDtlsTxDtlsRefsInstrIdElementTextContent = "";
        if (ntryDtlsTxDtlsRefsInstrIdElement != null) {
            ntryDtlsTxDtlsRefsInstrIdElementTextContent = ntryDtlsTxDtlsRefsInstrIdElement.getTextContent();
        }

        return ntryDtlsTxDtlsRefsInstrIdElementTextContent.trim().equalsIgnoreCase(refForAccOwner.trim())
                ? supplementaryDetailsInitialPart
                : supplementaryDetailsInitialPart + " " + ntryDtlsTxDtlsRefsInstrIdElementTextContent;
    }

    private static String getSupplementaryDetails2(Element ntryDtlsTxDtlsRefsMsgIdElement, String refForAccOwner, String supplementaryDetails) {
        String ntryDtlsTxDtlsRefsMsgIdElementTextContent = "";
        if (ntryDtlsTxDtlsRefsMsgIdElement != null) {
            ntryDtlsTxDtlsRefsMsgIdElementTextContent = ntryDtlsTxDtlsRefsMsgIdElement.getTextContent();
        }

        return ntryDtlsTxDtlsRefsMsgIdElementTextContent.trim().equalsIgnoreCase(refForAccOwner.trim())
                ? supplementaryDetails
                : supplementaryDetails + " " + ntryDtlsTxDtlsRefsMsgIdElementTextContent;
    }

    private boolean checkIfFileIsForTheGivenReconDate(
            String filename,
            Date reconDate,
            Path sourcePath,
            Date fileDate,
            String fileDateString,
            boolean fileIsForTheGivenReconDate,
            Map<String, Path> filesToMove,
            Long glId
    ) {
        if (!fileDate.equals(reconDate)) {
            log.error("Stmt File Belongs To Recon For Date {} (yyyy-MM-dd)!", fileDateString);
            fileIsForTheGivenReconDate = false;

            //Add to filesToMove Map
            if (!Objects.isNull(glId)) {
                String key = fileDateString + "~" + filename + "~" + glId;
                filesToMove.put(key, sourcePath);
            }

        }
        return fileIsForTheGivenReconDate;
    }

    private void dumpMTFilesCorrectly(String date, Map<String, Path> filesToMove, Set<Long> glIds) {
        if (!filesToMove.isEmpty()) {

            log.info("\n");
            log.info("Dumping stmt files for other dates encountered in the {} folder into their right folders",
                    date
            );

            for (Map.Entry<String, Path> entry : filesToMove.entrySet()) {
                try {

                    //Key is `actualDate(yyyy-MM-dd) + "~" + filename + "~" + glId` and Value is `sourcePath(Path)`
                    String[] details = entry.getKey().split("~");
                    String actualDate = details[0];
                    String filename = details[1];
                    Long glId = Long.valueOf(details[2]);

                    Path sourcePath = entry.getValue();

                    log.info("File {} belongs to recon for date {}! Dumping file in the necessary folder.....",
                            filename, actualDate
                    );

                    //Fetch local path
                    SourceLocationFileConfigDTO sourceLocation = sourceLocationRepository
                            .findDistinctThirdParty(Set.of(glId))
                            .stream()
                            .findFirst()
                            .orElse(null);

                    if (Objects.isNull(sourceLocation)) {
                        Set<Long> filteredGlIds = glIds
                                .stream()
                                .filter(id -> !glId.equals(id))
                                .collect(Collectors.toSet());

                        if (!filteredGlIds.isEmpty()) {
                            sourceLocation = sourceLocationRepository
                                    .findDistinctThirdParty(filteredGlIds)
                                    .stream()
                                    .findFirst()
                                    .orElse(null);
                        }

                        if (Objects.isNull(sourceLocation)) continue;
                    }

                    String directoryPath = sourceLocation.getLocalPath();

                    // Resolve path with placeholders if they exist
                    if (directoryPath.contains("{")) {
                        directoryPath = transactionFilePreview.resolvePath(directoryPath, actualDate, null);
                        log.info("Resolved path from '{}' to '{}'", sourceLocation.getLocalPath(), directoryPath);

                    } else {
                        // Legacy path handling (backward compatibility) - only if no placeholders were used
                        String formattedDate = formatFileDate(actualDate, sourceLocation.getFileDateFormat());
                        directoryPath = directoryPath + sourceLocation.getFileName() + formattedDate;
                        log.info("Legacy path encountered");
                    }

                    // Create directory and move file to the new directory
                    Path path = Paths.get(directoryPath);
                    Files.createDirectories(path);
                    log.info("Folder Created: " + path);

                    Path destPath = Paths.get(directoryPath, filename);
                    Files.move(sourcePath, destPath, StandardCopyOption.REPLACE_EXISTING);
                    log.info("{} file moved to: {}", filename, destPath);

                    audit.log("NOSTRO_FILE_READER",
                            AuditEventType.UPDATE,
                            AuditEventStatus.SUCCESS,
                            null,
                            String.format("Dumping file %s in the folder for date %s and removing it from its current folder(%s)",
                                    filename,
                                    actualDate,
                                    date)
                    );

                } catch (Exception e) {
                    log.error("Error encountered when handling entry with key {}: {}",
                            entry.getKey(), e.getMessage(), e
                    );
                }

            }

        }

    }

    public Set<String> recordBalances(
            Map<Long, List<TransactionRecord>> transactionsByGl,
            Map<Long, Balances> balancesByGl,
            Map<String, Long> glIdFromStmtAcMap,
            Map<Long, Double> accountClosingBalances,
            Map<Long, Double> accountOpeningBalances
    ) {

        Set<String> accountsWithoutFiles = new HashSet<>();

        log.info("---------- Recording Balances ----------");

        for (Map.Entry<String, Long> entry : glIdFromStmtAcMap.entrySet()) {
            String ac = entry.getKey();
            Long glId = entry.getValue();

            Balances balances = new Balances();
            balances.setAccount(ac);

            log.info("Recording balance details for account: {}", ac);

            if (transactionsByGl.containsKey(glId)) {
                log.info("Account {} has {} transactions ", ac, transactionsByGl.get(glId).size());

                //Closing Balance
                Double closingBalance = accountClosingBalances.get(glId);
                if (Objects.isNull(closingBalance)) {
                    log.warn("Last file not present for this account! Some files could have been left out during file transfer!");
                    accountsWithoutFiles.add(ac);
                    balances.setClosingBalance(0.0);

                } else {
                    balances.setClosingBalance(closingBalance);
                }

                //Opening Balance
                Double openingBalance = accountOpeningBalances.get(glId);
                if (Objects.isNull(openingBalance)) {
                    log.warn("First file not present for this account! Some files could have been left out during file transfer!");
                    accountsWithoutFiles.add(ac);
                    balances.setOpeningBalance(0.0);

                } else {
                    balances.setOpeningBalance(openingBalance);
                }


            } else {
                log.info("Account {} has NO transactions ", ac);

                if (accountClosingBalances.containsKey(glId)) {
                    System.out.println("File exists");
                    //Closing Balance
                    Double closingBalance = accountClosingBalances.get(glId);
                    balances.setClosingBalance(closingBalance);

                    //Opening Balance
                    Double openingBalance = accountOpeningBalances.get(glId);
                    balances.setOpeningBalance(openingBalance);

                } else {
                    System.out.println("No file exists!");
                    accountsWithoutFiles.add(ac);

                    balances.setOpeningBalance(0.0);
                    balances.setClosingBalance(0.0);

                    glBalanceRepository.findLastBalanceBySourceType(glId, SourceType.DESTINATION).ifPresent(glBalance -> {
                        if (!Objects.isNull(glBalance.getClosingBalance())) {
                            balances.setOpeningBalance(glBalance.getClosingBalance());
                            balances.setClosingBalance(glBalance.getClosingBalance());
                        }
                    });
                }

                transactionsByGl.put(glId, new ArrayList<>());

            }

            DecimalFormat formatter = new DecimalFormat("#,##0.00");
            log.info(" Opening Balance: {} ------ Closing Balance: {} ",
                    formatter.format(balances.getOpeningBalance()),
                    formatter.format(balances.getClosingBalance())
            );
            balancesByGl.put(glId, balances);

        }

        return accountsWithoutFiles;

    }

    private static void checkForMissingSqNumbersPerAccount(
            Map<String, Map<Integer, List<String>>> fileSqNumbers,
            Map<String, List<Integer>> missingFileSqNumbers,
            Map<String, Map<Integer, List<String>>> fileStmtNumbers,
            Map<Long, Double> accountClosingBalances,
            Map<String, Long> glIdFromStmtAcMap,
            Map<String, Map<Integer, List<String>>> duplicateFileSqNumbers
    ) {

        log.info("---------- Checking for missing/duplicate sequence numbers in stmt files for each account ----------");
        for (Map.Entry<String, Map<Integer, List<String>>> entry : fileSqNumbers.entrySet()) {
            String ac = entry.getKey();
            log.info("Checking account {}", ac);

            Map<Integer, List<String>> sqNumbersMap = entry.getValue();
            List<Integer> sqNumbers = new ArrayList<>(sqNumbersMap.keySet());

            Map<Integer, List<String>> stmtNumbersMap = fileStmtNumbers.get(ac);
            List<Integer> stmtNumbers = null;
            if (stmtNumbersMap != null) stmtNumbers = new ArrayList<>(stmtNumbersMap.keySet());

            boolean useMTSqNumbers = true;


            //Check sqNumbers first

            Collections.sort(sqNumbers);

            int expectedNumber = 1;
            boolean hasDuplicates = false;

            hasDuplicates = checkForDuplicateAndMissingNumbers(
                    sqNumbers,sqNumbersMap, hasDuplicates,
                    missingFileSqNumbers, ac, expectedNumber
            );


            if (hasDuplicates) {
                log.info("Found duplicates in sequence numbers list. Checking statement numbers list...");

                // Check stmtNumbers

                if (stmtNumbers != null) {
                    Collections.sort(stmtNumbers);

                    boolean alsoHasDuplicates = false;

                    alsoHasDuplicates = checkForDuplicateAndMissingNumbers(
                            stmtNumbers, stmtNumbersMap, alsoHasDuplicates,
                            missingFileSqNumbers, ac, expectedNumber
                    );


                    if (alsoHasDuplicates) {
                        log.error("Also Found Duplicates in Statement Numbers List!!!");

                        int minSqNumber = sqNumbers.isEmpty() ? Integer.MAX_VALUE : sqNumbers.get(0);
                        int minStmtNumber = stmtNumbers.isEmpty() ? Integer.MAX_VALUE : stmtNumbers.get(0);

                        if (minStmtNumber < minSqNumber) useMTSqNumbers = false;

                        if (useMTSqNumbers) {
                            handleDuplicateSqNumbers(duplicateFileSqNumbers, sqNumbersMap, ac);
                        } else {
                            handleDuplicateSqNumbers(duplicateFileSqNumbers, stmtNumbersMap, ac);
                        }

                    }

                }

            }


            //Check for last file
            if (!missingFileSqNumbers.containsKey(ac)
                    && !duplicateFileSqNumbers.containsKey(ac)
                    && !accountClosingBalances.containsKey(glIdFromStmtAcMap.get(ac))
            ) {
                Integer secondLastSequenceNumber;
                if (useMTSqNumbers) {
                    secondLastSequenceNumber = sqNumbers.get(sqNumbers.size() - 1);
                } else {
                    secondLastSequenceNumber = stmtNumbers.get(stmtNumbers.size() - 1);
                }
                missingFileSqNumbers.put(ac, new ArrayList<>(List.of(secondLastSequenceNumber + 1)));
            }


            //Stop the check if there are missing or duplicate Files
            if (missingFileSqNumbers.containsKey(ac) || duplicateFileSqNumbers.containsKey(ac)) break;

        }

        log.info("---------- Done with the checks ----------");

    }

    private static void handleDuplicateSqNumbers(
            Map<String, Map<Integer, List<String>>> duplicateMTSqNumbers,
            Map<Integer, List<String>> sqNumbersMap,
            String ac
    ) {
        for (Map.Entry<Integer, List<String>> entry :  sqNumbersMap.entrySet()) {

            // Get the duplicates
            if (entry.getValue().size() > 1) {
                duplicateMTSqNumbers.computeIfAbsent(ac, k -> new HashMap<>()).put(entry.getKey(), entry.getValue());
                break;
            }

        }
    }

    private static boolean checkForDuplicateAndMissingNumbers(
            List<Integer> testSqNumbers,
            Map<Integer, List<String>> testSqNumbersMap,
            boolean hasDuplicates,
            Map<String, List<Integer>> missingFileSqNumbers,
            String ac,
            int expectedNumber
    ) {
        for (Integer sqNumber : testSqNumbers) {

            // Check for duplicates
            if (testSqNumbersMap.get(sqNumber).size() > 1) {
                hasDuplicates = true;
                missingFileSqNumbers.remove(ac);
                break;
            }

            expectedNumber = findMissingNumbers(expectedNumber, sqNumber, missingFileSqNumbers, ac);
        }
        return hasDuplicates;
    }

    private static int findMissingNumbers(
            int expectedNumber,
            int sqNumber,
            Map<String, List<Integer>> missingFileSqNumbers,
            String ac
    ) {
        while (expectedNumber < sqNumber) {
            missingFileSqNumbers.computeIfAbsent(ac, k -> new ArrayList<>()).add(expectedNumber);
            expectedNumber++;
        }

        expectedNumber++;
        return expectedNumber;
    }

    public void addToNestedMap(
            Map<String, Map<Integer, List<String>>> nestedMap,
            String ac,
            Integer sqOrStmtNumber,
            String fileName
    ) {
        if (!nestedMap.containsKey(ac)) {
            nestedMap.put(ac, new HashMap<>());
        }

        Map<Integer, List<String>> innerMap = nestedMap.get(ac);

        if (!innerMap.containsKey(sqOrStmtNumber)) {
            innerMap.put(sqOrStmtNumber, new ArrayList<>());
        }

        List<String> fileNames = innerMap.get(sqOrStmtNumber);
        fileNames.add(fileName);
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

    public void configureNostroFileColumns() {
        log.info("----- Configuring Nostro file columns -----");

        List<NostroFileColumnConfig> columnConfigs = COLUMN_DETAILS
                .entrySet()
                .stream()
                .map(e -> new NostroFileColumnConfig(
                        null,
                        e.getKey(),
                        e.getValue().columnHeader(),
                        e.getValue().columnType()
                ))
                .toList();

        nostroFileColumnConfigRepo.saveAll(columnConfigs);

        log.info("----- Done configuring {} Nostro file columns -----", columnConfigs.size());
    }

    private BigDecimal parseNumericString(String numericStr) {
        if (numericStr == null || numericStr.isBlank()) return BigDecimal.ZERO;
        // Remove all non-digit, non-comma, non-dot, non-minus characters
        String cleaned = numericStr.replaceAll("[^\\d.,-]", "");
        if (cleaned.isEmpty()) return BigDecimal.ZERO;
        boolean negative = cleaned.startsWith("-");
        if (negative) cleaned = cleaned.substring(1);
        cleaned = cleaned.replace(',', '.');
        int lastDot = cleaned.lastIndexOf('.');
        if (lastDot != -1) {
            String before = cleaned.substring(0, lastDot).replace(".", "");
            String after = cleaned.substring(lastDot);
            cleaned = before + after;
        } else {
            cleaned = cleaned.replace(".", "");
        }
        if (negative) cleaned = "-" + cleaned;
        return new BigDecimal(cleaned);
    }

    private String normalizeBic(String bic) {
        if (bic == null) return null;
        bic = bic.trim();
        if (bic.length() > 8) {
            bic = bic.substring(0, 8);
        }
        return bic;
    }

}
