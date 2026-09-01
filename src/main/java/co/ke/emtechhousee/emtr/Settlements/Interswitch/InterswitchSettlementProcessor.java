package co.ke.emtechhousee.emtr.Settlements.Interswitch;

import co.ke.emtechhousee.emtr.Settlements.Interswitch.processors.*;
import co.ke.emtechhousee.emtr.Settlements.shared.repository.SettlementRepository;
import co.ke.emtechhousee.emtr.Settlements.shared.Interface.PostingFileGenerator;
import co.ke.emtechhousee.emtr.Settlements.shared.Interface.SettlementProcessor;
import co.ke.emtechhousee.emtr.Settlements.shared.dto.SettlementProcessRequest;
import co.ke.emtechhousee.emtr.Settlements.shared.dto.SettlementProcessResponse;
import co.ke.emtechhousee.emtr.Settlements.shared.model.Settlements;
import co.ke.emtechhousee.emtr.Settlements.shared.service.*;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.repository.FileConfigRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Models.SourceLocation;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Repository.SourceLocationRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;

import co.ke.emtechhousee.emtr.Auditing.AuditTrail.AuditTrailProvider;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Enum.ReconMgtStatus;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Repository.ReconMgtRepo;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Service.ReconMgtService;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceValidationException;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import co.ke.emtechhousee.emtr.Auth.User.UserRepository;
import org.springframework.security.core.context.SecurityContextHolder;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventStatus;
import co.ke.emtechhousee.emtr.Auditing.AuditTrail.enums.AuditEventType;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.*;
import java.math.BigDecimal;
import java.text.SimpleDateFormat;
import java.util.*;
import java.time.Instant;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;



@Service("INTERSWITCH")
@RequiredArgsConstructor
@Slf4j
public class InterswitchSettlementProcessor implements SettlementProcessor, PostingFileGenerator {

    private final SettlementRepository settlementsRepository;
    private final ModuleTypeRepo moduleRepository;
    private final SourceLocationRepository sourceLocationRepository;
    private final FileConfigRepository fileConfigRepository;

    private final AgencyTransactionsReader agencyReader;
    private final PesaConnectTransactionsReader pesaConnectReader;
    private final InterswitchReversalRefundReader reversalReader;
    private final MpesaReversalRefundReader mpesaRefundReader;
    private final MpesaTransactionsReader mpesaReader;
    private final PesaPointStatementReader statementReader;

    private final ReconMgtService reconMgtService;
    private final ReconMgtRepo reconMgtRepo;
    private final AuditTrailProvider audit;
    private final UserRepository userRepository;
    
    // File name prefixes — single source of truth, avoids repeated toLowerCase() scatter
    private static final String PREFIX_PESACONNECT  = "pesaconnect transaction details_family_";
    private static final String PREFIX_AGENCY       = "interswitch agency transaction details_family_";
    private static final String PREFIX_REFUND       = "refund details v2_family_";
    private static final String PREFIX_MPESA_REFUND = "mpesa refund details_family mpesa_";
    private static final String PREFIX_MPESA        = "mpesa transaction details_family mpesa_";
    private static final String PREFIX_STATEMENT    = "pesapoint statement_family_";

    private static final String TX_TYPE_CASH_WITHDRAWAL = "INTERSWITCH_CASH_WITHDRAWAL";

    /** KES 30 credit commission charged to the issuing bank per cash withdrawal */
    private static final BigDecimal CWD_COMMISSION_CREDIT = new BigDecimal("30");

    /** KES 50 debit commission charged to the customer per cash withdrawal */
    private static final BigDecimal CWD_COMMISSION_DEBIT  = new BigDecimal("50");

    private static final String DATE_FOLDER_FORMAT = "yyyyMMdd";

    private static final Set<String> PESAPOINT_STATEMENT_TYPES = Set.of(
            "MERCHANT_ACQ_FAMILY",
            "MERCHANT_ACQ_OTHERS",
            "CASH_MERCHANT_ACQ",
            "MANUAL_REVERSAL_ACQ_FAMILY",
            "TXN_CHARGES"
    );

    private String getCurrentUser() {
        String email = SecurityContextHolder.getContext().getAuthentication().getName();
        return userRepository.findByEmail(email)
                .map(u -> u.getFirstName() + " " + u.getLastName())
                .orElse(email);
    }

    
    @Override
    public SettlementProcessResponse process(SettlementProcessRequest request) {

        Instant executionStartTime = Instant.now();
        int totalRead     = 0;
        int totalInserted = 0;
        List<Settlements> batch = new ArrayList<>();

        //  Resolve module & GL upfront so guard logic has access 
        ModuleType moduleType = moduleRepository.findById(request.getModuleTypeId())
                .orElseThrow(() -> new RuntimeException(
                        "ModuleType not found for id: " + request.getModuleTypeId()));

        GlMaintenance glMaintenance = moduleType.getGlMaintenances().stream()
                .findFirst()
                .orElseThrow(() -> new RuntimeException(
                        "No GL Maintenance linked to ModuleType id: " + request.getModuleTypeId()));

        Date processingDate = parseSettlementDate(request.getSettlementDate());

        //  Guard: block if COMPLETED or IN_PROGRESS
        reconMgtRepo.findByModuleTypeAndReconDate(moduleType, processingDate).ifPresent(existing -> {
            if (ReconMgtStatus.COMPLETED.equals(existing.getStatus())) {
                audit.log("Interswitch settlements", AuditEventType.INITIATE, AuditEventStatus.FAILED,
                        Map.of("moduleTypeId", request.getModuleTypeId(),
                               "date", request.getSettlementDate(),
                               "module", moduleType.getModuleName(),
                               "reason", "Interswitch Settlement already COMPLETED"),
                        "Interswitch Settlement initiation blocked for " + request.getSettlementDate() + " - already COMPLETED");
                throw new ResourceValidationException(
                        "Interswitch settlement for " + request.getSettlementDate() + " has already been completed. "
                        + "Rollback the settlement or contact system admin if reprocessing is required.");
            }
            if (ReconMgtStatus.IN_PROGRESS.equals(existing.getStatus())) {
                audit.log("Interswitch Settlement", AuditEventType.INITIATE, AuditEventStatus.FAILED,
                        Map.of("moduleTypeId", request.getModuleTypeId(),
                               "date", request.getSettlementDate(),
                               "module", moduleType.getModuleName(),
                               "reason", "Interswitch Settlement already IN_PROGRESS"),
                        "Interswitch Settlement initiation blocked for " + request.getSettlementDate() + " - currently IN_PROGRESS");
                throw new ResourceValidationException(
                        "Interswitch settlement for " + request.getSettlementDate() + " is currently in progress. "
                        + "Wait for it to complete or fail before re-initiating.");
            }
        });

        //  Mark IN_PROGRESS
        reconMgtService.saveReconMgtDetails(moduleType, List.of(glMaintenance), processingDate,
                executionStartTime, executionStartTime, ModuleType.ProcessType.SETTLEMENT,
                ReconMgtStatus.IN_PROGRESS, null);
        audit.log("Interswitch settlement", AuditEventType.INITIATE, AuditEventStatus.IN_PROGRESS,
                Map.of("moduleTypeId", request.getModuleTypeId(),
                       "date", request.getSettlementDate(),
                       "module", moduleType.getModuleName()),
                "Interswitch Settlement initiated by " + getCurrentUser() + " for " + request.getSettlementDate());

        try {
            List<FileConfig> fileConfigs = fileConfigRepository
                    .findAllByGlMaintenanceIdAndSourceType(glMaintenance.getId(), SourceType.SETTLEMENT);
            if (fileConfigs.isEmpty()) {
                throw new RuntimeException(
                        "No FileConfig records found for GL Maintenance id: " + glMaintenance.getId());
            }

            String dateFolderSegment = new SimpleDateFormat(DATE_FOLDER_FORMAT).format(processingDate);

            for (FileConfig config : fileConfigs) {
                SourceLocation sourceLocation = sourceLocationRepository
                        .findByReconFileConfigId(config.getId())
                        .orElseThrow(() -> new RuntimeException(
                                "SourceLocation not found for FileConfig id: " + config.getId()
                                + " (fileName: " + config.getFileName() + ")"));

                String configuredPath = sourceLocation.getLocalPath();

                String fullFolderPath = configuredPath
                        .replace("{date:yyyyMMdd}", dateFolderSegment);

                fullFolderPath = normaliseTrailingSlash(fullFolderPath);

                log.info("Resolved Interswitch settlement path: {}", fullFolderPath);

                int read = processFolder(
                        fullFolderPath,
                        config,
                        moduleType,
                        glMaintenance,
                        batch,
                        processingDate
                );

                totalRead += read;
            }

            if (!batch.isEmpty()) {
                settlementsRepository.saveAll(batch);
                totalInserted = batch.size();
                log.info("Successfully inserted {} transactions", totalInserted);
            } else {
                log.warn("No transactions found across all configured folders");
            }

            //  Mark COMPLETED
            reconMgtService.saveReconMgtDetails(moduleType, List.of(glMaintenance), processingDate,
                    executionStartTime, Instant.now(), ModuleType.ProcessType.SETTLEMENT,
                    ReconMgtStatus.COMPLETED, null);
            audit.log("Interswitch settlements", AuditEventType.COMPLETE, AuditEventStatus.SUCCESS,
                    Map.of("moduleTypeId", request.getModuleTypeId(),
                           "date", request.getSettlementDate(),
                           "module", moduleType.getModuleName()),
                    "Interswitch Settlement completed by " + getCurrentUser() + " for " + request.getSettlementDate());

            return SettlementProcessResponse.builder()
                    .status("SUCCESS")
                    .message("INTERSWITCH Settlement processed successfully")
                    .totalLinesRead(totalRead)
                    .totalInserted(totalInserted)
                    .totalSkipped(totalRead - totalInserted)
                    .build();

        } catch (ResourceNotFoundException ex) {
            //  Known resource errors: audit, persist FAILED, then re-throw 
            log.error("Resource not found during INTERSWITCH processing: {}", ex.getMessage());
            audit.log("Interswitch settlement", AuditEventType.INITIATE, AuditEventStatus.FAILED,
                    Map.of("moduleTypeId", request.getModuleTypeId(),
                           "date", request.getSettlementDate(),
                           "module", moduleType.getModuleName(),
                           "error", String.valueOf(ex.getMessage())),
                    "Interswitch Settlement FAILED for " + request.getSettlementDate()
                    + ": " + ex.getMessage());
            persistFailedStatus(moduleType, glMaintenance, processingDate, executionStartTime, request);
            throw ex;

        } catch (Exception ex) {
            //  All other errors: audit, persist FAILED, return response 
            log.error("[IS] Settlement FAILED for moduleTypeId={}, date={}: {}",
                    request.getModuleTypeId(), request.getSettlementDate(), ex.getMessage(), ex);
            audit.log("IMTS - Interswitch", AuditEventType.INITIATE, AuditEventStatus.FAILED,
                    Map.of("moduleTypeId", request.getModuleTypeId(),
                           "date", request.getSettlementDate(),
                           "module", moduleType.getModuleName(),
                           "error", String.valueOf(ex.getMessage())),
                    "Settlement FAILED for " + request.getSettlementDate() + ": " + ex.getMessage());
            persistFailedStatus(moduleType, glMaintenance, processingDate, executionStartTime, request);

            return SettlementProcessResponse.builder()
                    .status("FAILED")
                    .message(ex.getMessage())
                    .totalLinesRead(totalRead)
                    .totalInserted(totalInserted)
                    .totalSkipped(totalRead - totalInserted)
                    .build();
        }
    }

    // ── Private helper to avoid duplicating the FAILED persistence 
    private void persistFailedStatus(ModuleType moduleType, GlMaintenance glMaintenance,
                                      Date processingDate, Instant executionStartTime,
                                      SettlementProcessRequest request) {
        try {
            reconMgtService.saveReconMgtDetails(moduleType, List.of(glMaintenance), processingDate,
                    executionStartTime, Instant.now(), ModuleType.ProcessType.SETTLEMENT,
                    ReconMgtStatus.FAILED, null);
        } catch (Exception statusEx) {
            log.error("Could not persist FAILED status for moduleTypeId={}, date={}: {}",
                    request.getModuleTypeId(), request.getSettlementDate(),
                    statusEx.getMessage(), statusEx);
        }
    }


    private int processFolder(String folderPath, FileConfig config, ModuleType moduleType,
                               GlMaintenance glMaintenance, List<Settlements> batch, Date settlementDate) {

        File folder = new File(folderPath);
        if (!folder.exists()) {
            throw new ResourceNotFoundException(
                    "Settlement folder does not exist: " + folder.getAbsolutePath());
        }
        if (!folder.isDirectory()) {
            throw new ResourceNotFoundException(
                    "Expected a directory but found a file: " + folder.getAbsolutePath());
        }

        String extension = (config.getFileExtension() != null
                ? config.getFileExtension() : ".pdf").toLowerCase();

        String requiredPrefix = resolvePrefix(config.getFileName());

        File[] matched = folder.listFiles(f -> {
            String name = f.getName().toLowerCase();
            return f.isFile() && name.startsWith(requiredPrefix) && name.endsWith(extension);
        });

        if (matched == null || matched.length == 0) {
            throw new ResourceNotFoundException(
                    "Required settlement file missing — prefix '" + requiredPrefix + extension
                    + "' not found in: " + folder.getAbsolutePath());
        }

        log.info("Found {} file(s) with prefix '{}' in {}", matched.length,
                requiredPrefix, folder.getAbsolutePath());

        int transactionsRead = 0;

        for (File file : matched) {
            try {
                List<Settlements> transactions = dispatchToReader(file, settlementDate);

                if (transactions == null || transactions.isEmpty()) {
                    log.warn("Reader returned no transactions for: {}", file.getAbsolutePath());
                    continue;
                }

                for (Settlements s : transactions) {
                    s.setModuleType(moduleType);
                    s.setGlMaintenance(glMaintenance);
                    batch.add(s);
                }

                transactionsRead += transactions.size();
                log.info("Read {} transaction(s) from: {}", transactions.size(), file.getName());

            } catch (ResourceNotFoundException ex) {
                throw ex;
            } catch (Exception ex) {
                log.error("Failed to process file: {} — {}", file.getAbsolutePath(), ex.getMessage(), ex);
            }
        }

        return transactionsRead;
    }


    private String resolvePrefix(String configFileName) {
        if (configFileName == null) {
            throw new RuntimeException("FileConfig fileName must not be null");
        }
        String lower = configFileName.toLowerCase();

        if (lower.contains("mpesa refund")) return PREFIX_MPESA_REFUND;
        if (lower.contains("mpesa"))        return PREFIX_MPESA;
        if (lower.contains("refund"))       return PREFIX_REFUND;
        if (lower.contains("pesaconnect")) return PREFIX_PESACONNECT;
        if (lower.contains("agency"))       return PREFIX_AGENCY;
        if (lower.contains("pesapoint statement")) return PREFIX_STATEMENT;

        throw new RuntimeException(
                "Cannot resolve file prefix for FileConfig fileName: " + configFileName);
    }


    private List<Settlements> dispatchToReader(File file, Date settlementDate) {
        String name = file.getName().toLowerCase();

        try {
            if (name.startsWith(PREFIX_MPESA_REFUND)) {
                return mpesaRefundReader.readTransactionFile(file, settlementDate);
            }
            if (name.startsWith(PREFIX_MPESA)) {
                return mpesaReader.readTransactionFile(file, settlementDate);
            }
            if (name.startsWith(PREFIX_PESACONNECT)) {
                return pesaConnectReader.readTransactionFile(file, settlementDate);
            }
            if (name.startsWith(PREFIX_AGENCY)) {
                return agencyReader.readTransactionFile(file, settlementDate);
            }
            if (name.startsWith(PREFIX_REFUND)) {
                return reversalReader.readTransactionFile(file, settlementDate);
            }
            if (name.startsWith(PREFIX_STATEMENT)) {
                return statementReader.readTransactionFile(file, settlementDate);
            }

            throw new ResourceNotFoundException(
                    "No reader matched file (unrecognised name pattern): " + file.getAbsolutePath());

        } catch (IOException e) {
            log.error("Failed to read PDF/Excel file: {} - {}", file.getAbsolutePath(), e.getMessage(), e);
            throw new RuntimeException("Error reading settlement file: " + file.getName(), e);
        }
    }


    private String determineSubFolder(String fileName) {
        if (fileName != null && fileName.toLowerCase().contains("mpesa")) return "MPESA";
        return "CWD_POS_AGENCY";
    }

    private String normaliseTrailingSlash(String path) {
        return (path != null && !path.endsWith("/")) ? path + "/" : path;
    }

    private Date parseSettlementDate(String dateStr) {
        try {
            return new SimpleDateFormat("yyyy-MM-dd").parse(dateStr);
        } catch (Exception ex) {
            throw new RuntimeException("Invalid settlement date format (expected yyyy-MM-dd): " + dateStr, ex);
        }
    }


   
    @Transactional(readOnly = true)
    @Override
    public byte[] generate(SettlementProcessRequest request) {
        try {
            Date settlementDate = new SimpleDateFormat("yyyy-MM-dd")
                    .parse(request.getSettlementDate());

            List<Settlements> settlements = settlementsRepository
                    .findByModuleAndDate(request.getModuleTypeId(), settlementDate);

            if (settlements.isEmpty()) {
                throw new RuntimeException(
                        "No settlements found for moduleTypeId=" + request.getModuleTypeId()
                                + " date=" + request.getSettlementDate());
            }

            InputStream templateStream = getClass().getClassLoader()
                    .getResourceAsStream("templates/sample_posting_batch.xlsm");

            if (templateStream == null) {
                throw new ResourceNotFoundException(
                        "Template not found on path: templates/sample_posting_batch.xlsm");
            }

            XSSFWorkbook workbook = new XSSFWorkbook(templateStream);
            Sheet sheet = workbook.getSheetAt(0);

            Row templateRow = sheet.getRow(1);
            if (templateRow == null) {
                throw new RuntimeException("Template row (row 1) not found in posting template");
            }

            int  lastColIndex    = templateRow.getLastCellNum() - 1;
            Cell templateEndCell = templateRow.getCell(lastColIndex);
            if (templateEndCell == null) {
                throw new RuntimeException("END column not found in template row 1");
            }

            CellStyle endCellStyle = templateEndCell.getCellStyle();
            String endCellValue    = templateEndCell.getCellType() == CellType.STRING
                    ? templateEndCell.getStringCellValue()
                    : "~~END~~";

            // Clear old data rows
            for (int i = 1; i <= sheet.getLastRowNum(); i++) {
                Row r = sheet.getRow(i);
                if (r != null) sheet.removeRow(r);
            }

            SimpleDateFormat displayDateFmt = new SimpleDateFormat("dd/MM/yyyy");
            Calendar cal = Calendar.getInstance();
            cal.setTime(settlementDate);
            String finCycle   = "FY" + cal.get(Calendar.YEAR);
            String periodCode = new SimpleDateFormat("MMM").format(new Date());

            BigDecimal totalDebits           = BigDecimal.ZERO;
            BigDecimal totalCredits          = BigDecimal.ZERO;
            BigDecimal totalCommissionDebits  = BigDecimal.ZERO;
            BigDecimal totalCommissionCredits = BigDecimal.ZERO;
            int rowNum = 1;
            int currNo = 1;

            for (Settlements s : settlements) {

                // ── Skip PesaPoint statement lines — they are written as 3 consolidated
                //    summary rows by writePesaPointSummaryRows(); exclude from balancing totals too
                if (PESAPOINT_STATEMENT_TYPES.contains(s.getTransactionType())) {
                    continue;
                }

                //  1. Write the main settlement row 
                Row mainRow = sheet.createRow(rowNum++);
                writeDataRow(mainRow, s, currNo++, finCycle, periodCode,
                        displayDateFmt, settlementDate, lastColIndex, endCellValue, endCellStyle);

                if ("D".equalsIgnoreCase(s.getPartTranType())) {
                    totalDebits  = totalDebits.add(s.getSettlementAmount());
                } else {
                    totalCredits = totalCredits.add(s.getSettlementAmount());
                }

                //  2. Commission row for cash-withdrawal transactions 
                //  C transaction → KES 30 credit commission only
                //  D transaction → KES 50 debit  commission only
                if (TX_TYPE_CASH_WITHDRAWAL.equals(s.getTransactionType())) {
                    if ("C".equalsIgnoreCase(s.getPartTranType())) {
                        Row commCreditRow = sheet.createRow(rowNum++);
                        writeCommissionRow(commCreditRow, s, currNo++, finCycle, periodCode,
                                displayDateFmt, settlementDate, lastColIndex, endCellValue,
                                endCellStyle, CWD_COMMISSION_CREDIT, "C");
                        totalCommissionCredits = totalCommissionCredits.add(CWD_COMMISSION_CREDIT);

                    } else if ("D".equalsIgnoreCase(s.getPartTranType())) {
                        Row commDebitRow = sheet.createRow(rowNum++);
                        writeCommissionRow(commDebitRow, s, currNo++, finCycle, periodCode,
                                displayDateFmt, settlementDate, lastColIndex, endCellValue,
                                endCellStyle, CWD_COMMISSION_DEBIT, "D");
                        totalCommissionDebits = totalCommissionDebits.add(CWD_COMMISSION_DEBIT);
                    }
                }
            }

            // Write the 3 PesaPoint summary rows AFTER the main loop
            // Pass current rowNum back; currNo is local to the helper so bump it here
            int[] result = writePesaPointSummaryRows(sheet, settlements, rowNum, currNo,
                    finCycle, periodCode, displayDateFmt, settlementDate,
                    lastColIndex, endCellValue, endCellStyle);
            rowNum = result[0];
            currNo = result[1];

            //  3. Balancing row when transaction debits ≠ credits 
            BigDecimal difference = totalDebits.subtract(totalCredits);
            if (difference.compareTo(BigDecimal.ZERO) != 0) {
                BigDecimal balancingAmount = difference.abs();
                String balancingType   = difference.compareTo(BigDecimal.ZERO) > 0 ? "C" : "D";

                Row row = sheet.createRow(rowNum++);
                String label = "Pesapoint Net Settlement dd "
                        + new SimpleDateFormat("dd.MM.yyyy").format(settlementDate);

                populateBaseColumns(row, currNo++, finCycle, periodCode, displayDateFmt, settlementDate);
                row.createCell(9).setCellValue(balancingAmount.doubleValue());
                row.createCell(10).setCellValue(balancingAmount.doubleValue());
                row.createCell(11).setCellValue(1);
                row.createCell(12).setCellValue("000000000002");
                row.createCell(13).setCellValue("000");
                row.createCell(14).setCellValue("ATA");
                row.createCell(15).setCellValue(balancingType);
                row.createCell(16).setCellValue(displayDateFmt.format(new Date()));
                row.createCell(17).setCellValue(label);
                row.createCell(lastColIndex - 1).setCellValue(new SimpleDateFormat("ddMMyyyy").format(settlementDate));
                Cell endCell = row.createCell(lastColIndex);
                endCell.setCellValue(endCellValue);
                endCell.setCellStyle(endCellStyle);
            }

            Row endRow = sheet.createRow(rowNum++);
            for (int i = 0; i <= lastColIndex; i++) {
                Cell terminalEndCell = endRow.createCell(i);
                terminalEndCell.setCellValue(endCellValue);
                terminalEndCell.setCellStyle(endCellStyle); // already red ✓
            }

            
            for (int i = 0; i <= lastColIndex; i++) sheet.autoSizeColumn(i);

            workbook.setForceFormulaRecalculation(true);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            workbook.write(bos);
            workbook.close();
            return bos.toByteArray();

        } catch (Exception ex) {
            throw new RuntimeException("Failed to generate posting file: " + ex.getMessage(), ex);
        }
    }


    /**
     * Writes the main settlement data row.
     */
    private void writeDataRow(Row row, Settlements s, int currNo,
                              String finCycle, String periodCode,
                              SimpleDateFormat dateFmt, Date settlementDate,
                              int lastColIndex, String endCellValue, CellStyle endCellStyle) {
        populateBaseColumns(row, currNo, finCycle, periodCode, dateFmt, settlementDate);
        row.createCell(9).setCellValue(s.getSettlementAmount().doubleValue());
        row.createCell(10).setCellValue(s.getSettlementAmount().doubleValue());
        row.createCell(11).setCellValue(1);
        row.createCell(12).setCellValue(s.getGl_account() != null ? s.getGl_account() : "L50210049");
        row.createCell(13).setCellValue("000");
        row.createCell(14).setCellValue("ATA");
        row.createCell(15).setCellValue(s.getPartTranType());
        row.createCell(16).setCellValue(dateFmt.format(new Date()));
        row.createCell(17).setCellValue(s.getTransParticular());
        row.createCell(lastColIndex - 1).setCellValue(s.getReferenceNumber());
        Cell endCell = row.createCell(lastColIndex);
        endCell.setCellValue(endCellValue);
        endCell.setCellStyle(endCellStyle);
    }

    /**
     * Writes a commission row immediately after a cash-withdrawal settlement row.
     *
     * <p>The commission row inherits the parent transaction's reference number and
     * prefixes "Commission " to its transParticular so it is clearly identifiable
     * in the posting file.
     *
     * @param commissionAmount KES 30 (credit) or KES 50 (debit)
     * @param partTranType     "C" for the KES 30 row, "D" for the KES 50 row
     */
    private void writeCommissionRow(Row row, Settlements parent, int currNo,
                                    String finCycle, String periodCode,
                                    SimpleDateFormat dateFmt, Date settlementDate,
                                    int lastColIndex, String endCellValue, CellStyle endCellStyle,
                                    BigDecimal commissionAmount, String partTranType) {
        populateBaseColumns(row, currNo, finCycle, periodCode, dateFmt, settlementDate);
        row.createCell(9).setCellValue(commissionAmount.doubleValue());
        row.createCell(10).setCellValue(commissionAmount.doubleValue());
        row.createCell(11).setCellValue(1);
        row.createCell(12).setCellValue(parent.getGl_account() != null ? parent.getGl_account() : "L50210049");
        row.createCell(13).setCellValue("000");
        row.createCell(14).setCellValue("ATA");
        row.createCell(15).setCellValue(partTranType);
        row.createCell(16).setCellValue(dateFmt.format(new Date()));
        // Prefix "Commission " to the parent's transParticular
        row.createCell(17).setCellValue("Commission " + parent.getTransParticular());
        // Same reference number as the originating withdrawal
        row.createCell(lastColIndex - 1).setCellValue(parent.getReferenceNumber());
        Cell endCell = row.createCell(lastColIndex);
        endCell.setCellValue(endCellValue);
        endCell.setCellStyle(endCellStyle);
    }

    /**
     * Populates the fixed leading columns shared by every row (data, commission, balancing).
     */
    private void populateBaseColumns(Row row, int currNo,
                                     String finCycle, String periodCode,
                                     SimpleDateFormat dateFmt, Date settlementDate) {
        row.createCell(0).setCellValue("EXTSYS");
        row.createCell(1).setCellValue("0050");
        row.createCell(2).setCellValue("000");
        row.createCell(3).setCellValue(currNo);
        row.createCell(4).setCellValue("O");
        row.createCell(5).setCellValue(finCycle);
        row.createCell(6).setCellValue(periodCode);
        row.createCell(7).setCellValue("KES");
        row.createCell(8).setCellValue(dateFmt.format(new Date()));
    }

    /**
     * Writes up to three PesaPoint-specific summary rows after the main data rows:
     *
     *  1. Merchant TXNs Acquired By Family Bank  (DEBIT,  GL L50210026)
     *  2. Transaction Charges                    (D or C, GL L50210026)
     *  3. Net PesaConnect Credit                 (CREDIT, GL L50210049)
     *       = Merchant TXNs Acquired By Others
     *       + Cash Merchant Txns Acq By Family Bank
     *       - Manual Reversals PesaConnect Acq By Family Bank (if present)
     *
     * @return the next available row number after writing these rows
     */

    private int[] writePesaPointSummaryRows(Sheet sheet,
                                        List<Settlements> settlements,
                                        int rowNum,
                                        int currNo,
                                        String finCycle,
                                        String periodCode,
                                        SimpleDateFormat dateFmt,
                                        Date settlementDate,
                                        int lastColIndex,
                                        String endCellValue,
                                        CellStyle endCellStyle) {

        Optional<Settlements> merchantFamilyOpt = settlements.stream()
                .filter(s -> "MERCHANT_ACQ_FAMILY".equals(s.getTransactionType()))
                .findFirst();

        Optional<Settlements> txnChargesOpt = settlements.stream()
                .filter(s -> "TXN_CHARGES".equals(s.getTransactionType()))
                .findFirst();

        BigDecimal othersAmount = settlements.stream()
                .filter(s -> "MERCHANT_ACQ_OTHERS".equals(s.getTransactionType()))
                .map(Settlements::getSettlementAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal cashMerchantAmount = settlements.stream()
                .filter(s -> "CASH_MERCHANT_ACQ".equals(s.getTransactionType()))
                .map(Settlements::getSettlementAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal manualReversalAmount = settlements.stream()
                .filter(s -> "MANUAL_REVERSAL_ACQ_FAMILY".equals(s.getTransactionType()))
                .map(Settlements::getSettlementAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        // ── Row 1: Merchant TXNs Acquired By Family Bank ─────────────────────
        if (merchantFamilyOpt.isPresent()) {
            Settlements mf = merchantFamilyOpt.get();
            Row row = sheet.createRow(rowNum++);
            populateBaseColumns(row, currNo++, finCycle, periodCode, dateFmt, settlementDate);
            row.createCell(9).setCellValue(mf.getSettlementAmount().doubleValue());
            row.createCell(10).setCellValue(mf.getSettlementAmount().doubleValue());
            row.createCell(11).setCellValue(1);
            row.createCell(12).setCellValue("L50210026");
            row.createCell(13).setCellValue("000");
            row.createCell(14).setCellValue("ATA");
            row.createCell(15).setCellValue("D");
            row.createCell(16).setCellValue(dateFmt.format(new Date()));
            row.createCell(17).setCellValue("Merchant TXNs Acquired By Family Bank");
            row.createCell(lastColIndex - 1).setCellValue(mf.getReferenceNumber());
            Cell end1 = row.createCell(lastColIndex);
            end1.setCellValue(endCellValue);
            end1.setCellStyle(endCellStyle);
        }

        // ── Row 2: Transaction Charges ────────────────────────────────────────
        if (txnChargesOpt.isPresent()) {
            String commission_label = "Pesapoint Settlement Comm dd "
                        + new SimpleDateFormat("dd.MM.yyyy").format(settlementDate);

            Settlements tc = txnChargesOpt.get();
            Row row = sheet.createRow(rowNum++);
            populateBaseColumns(row, currNo++, finCycle, periodCode, dateFmt, settlementDate);
            row.createCell(9).setCellValue(tc.getSettlementAmount().doubleValue());
            row.createCell(10).setCellValue(tc.getSettlementAmount().doubleValue());
            row.createCell(11).setCellValue(1);
            row.createCell(12).setCellValue("L50210026");
            row.createCell(13).setCellValue("000");
            row.createCell(14).setCellValue("ATA");
            row.createCell(15).setCellValue(tc.getPartTranType());
            row.createCell(16).setCellValue(dateFmt.format(new Date()));
            row.createCell(17).setCellValue(commission_label);
            row.createCell(lastColIndex - 1).setCellValue(tc.getReferenceNumber());
            Cell end2 = row.createCell(lastColIndex);
            end2.setCellValue(endCellValue);
            end2.setCellStyle(endCellStyle);
        }

        // ── Row 3: Net PesaConnect (Others + Cash - Manual Reversals) ─────────
        BigDecimal netPesaConnect = othersAmount.add(cashMerchantAmount).subtract(manualReversalAmount);
        if (netPesaConnect.compareTo(BigDecimal.ZERO) != 0) {
            String partTranType = netPesaConnect.compareTo(BigDecimal.ZERO) > 0 ? "C" : "D";
            String referenceNumber = settlements.stream()
                    .map(Settlements::getReferenceNumber)
                    .filter(r -> r != null && !r.isBlank())
                    .findFirst()
                    .orElse("");

            Row row = sheet.createRow(rowNum++);
            populateBaseColumns(row, currNo++, finCycle, periodCode, dateFmt, settlementDate);
            row.createCell(9).setCellValue(netPesaConnect.abs().doubleValue());
            row.createCell(10).setCellValue(netPesaConnect.abs().doubleValue());
            row.createCell(11).setCellValue(1);
            row.createCell(12).setCellValue("I03006044");
            row.createCell(13).setCellValue("000");
            row.createCell(14).setCellValue("ATA");
            row.createCell(15).setCellValue(partTranType);
            row.createCell(16).setCellValue(dateFmt.format(new Date()));
            row.createCell(17).setCellValue(
                    "Merchant TXNs Acquired By Others + Cash Merchant - Manual Reversals");
            row.createCell(lastColIndex - 1).setCellValue(new SimpleDateFormat("ddMMyyyy").format(settlementDate));
            Cell end3 = row.createCell(lastColIndex);
            end3.setCellValue(endCellValue);
            end3.setCellStyle(endCellStyle);
        }

        return new int[]{rowNum, currNo};  // ← return both counters
    }
    
}