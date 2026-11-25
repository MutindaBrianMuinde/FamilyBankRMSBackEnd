package co.ke.emtechhousee.emtr.ReconEngine.services.outstandingonboarding;

import co.ke.emtechhousee.emtr.ReconEngine.enums.SkipReason;
import co.ke.emtechhousee.emtr.ReconEngine.dtos.SkippedRow;
import co.ke.emtechhousee.emtr.ReconEngine.dtos.TransactionUploadSummary;

import co.ke.emtechhousee.emtr.ReconEngine.helperClasses.ReconHelperMethods;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.*;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleSession;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleSessionRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.ReconEngine.enums.OnboardingStatus;
import co.ke.emtechhousee.emtr.Utils.Consants.CONSTANTS;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Service.ReconMgtService;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.jdbc.core.JdbcTemplate;

import java.io.IOException;
import java.math.BigDecimal;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.time.LocalDateTime;
import com.github.pjfanning.xlsx.StreamingReader;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.security.*;

import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;


@Service
@RequiredArgsConstructor
@Transactional
@Slf4j
public class OnboardExceptionsService {

    private final GlMaintenanceRepository glMaintenanceRepository;
    private final ModuleTypeRepo moduleTypeRepository;
    private static final int BATCH_SIZE = 10000;
    private final ReconHelperMethods helperMethods;
    private final OnboardingBatchRepository onboardingBatchRepository;
    private final OnboardingBatchTracker onboardingBatchTracker;
    private final JdbcTemplate jdbcTemplate;   

    @PersistenceContext
    private EntityManager entityManager;


    private static final List<DateTimeFormatter> DATE_FORMATTERS = List.of(
            DateTimeFormatter.ofPattern("d-MMM-yy"),
            DateTimeFormatter.ofPattern("d-MMM-yyyy"),
            DateTimeFormatter.ofPattern("dd/MM/yyyy"),
            DateTimeFormatter.ofPattern("d/M/yyyy"),
            DateTimeFormatter.ofPattern("yyyy-MM-dd"),
            DateTimeFormatter.ofPattern("dd-MM-yyyy"),
            DateTimeFormatter.ofPattern("MM/dd/yyyy"),
            DateTimeFormatter.ofPattern("d MMM yyyy"),
            DateTimeFormatter.ofPattern("dd MMM yyyy"),
            DateTimeFormatter.ofPattern("dd.MM.yyyy"),

            DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm:ss"),  
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss"),
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"),
            DateTimeFormatter.ofPattern("MM/dd/yyyy HH:mm:ss"),
            DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm:ss"),
            DateTimeFormatter.ofPattern("d/M/yyyy HH:mm:ss")
    );

    private static final DataFormatter DATA_FORMATTER = new DataFormatter();

    private String getCellDisplayString(Cell cell) {
            if (cell == null) return null;
            String s = DATA_FORMATTER.formatCellValue(cell).trim();
            // Expand accidental exponent if it survived
            if (s.matches("[-+]?\\d+(\\.\\d+)?[eE][-+]?\\d+")) {
                try { return new java.math.BigDecimal(s).toBigInteger().toString(); }
                catch (NumberFormatException ignored) { }
            }
            return s;
        }


        private void logOversizedExcelRow(
            Row row,
            Object[] args,
            String[] columnNames
    ) {
        if (row == null || args == null) {
            return;
        }

        for (int i = 0; i < args.length && i < columnNames.length; i++) {

            Object value = args[i];

            if (value instanceof String str && str.length() > 500) {

                DataFormatter formatter = new DataFormatter();

                StringBuilder entireRow = new StringBuilder();

                for (int cellIndex = 0; cellIndex < row.getLastCellNum(); cellIndex++) {

                    String cellValue = formatter.formatCellValue(
                            row.getCell(cellIndex)
                    );

                    entireRow.append("Column ")
                            .append(cellIndex + 1)
                            .append(": ")
                            .append(cellValue)
                            .append(" | ");
                }

                log.error(
                        """
                        ==========================================
                        OVERSIZED EXCEL TRANSACTION DETECTED
                        Excel Sheet Row Number: {}
                        Database Column: {}
                        Value Length: {}
                        Offending Value: {}
                        Entire Excel Row:
                        {}
                        ==========================================
                        """,
                        row.getRowNum() + 1,
                        columnNames[i],
                        str.length(),
                        str.substring(0, Math.min(str.length(), 200)),
                        entireRow
                );
            }
        }
    }


    public TransactionUploadSummary importTransactions(MultipartFile file,
                                                       Long moduleTypeId,
                                                       Long glMaintenanceId,
                                                       boolean saveToDb) {

        BigDecimal totalDebit = BigDecimal.ZERO;
        BigDecimal totalCredit = BigDecimal.ZERO;
        int totalCount = 0;
        List<SkippedRow> skippedRows = new ArrayList<>();
        // Set<Date> touchedReconDates = new HashSet<>(); // keep only if you still need it later

        GlMaintenance glMaintenance = glMaintenanceRepository.findById(glMaintenanceId)
                .orElseThrow(() -> new ResourceNotFoundException("GL Maintenance not found: " + glMaintenanceId));
        ModuleType moduleType = moduleTypeRepository.findById(moduleTypeId)
                .orElseThrow(() -> new ResourceNotFoundException("Module Type not found: " + moduleTypeId));

        Long batchId = null;
        if (saveToDb) {
            byte[] fileBytes;
            try {
                fileBytes = file.getBytes();
            } catch (IOException e) {
                return emptyResult("Could not read file: " + e.getMessage());
            }
            String fileHash = computeSha256(fileBytes);

            boolean alreadyOnboarded = onboardingBatchRepository
                    .existsByFileHashAndModuleType_IdAndGlMaintenance_IdAndStatus(
                            fileHash, moduleTypeId, glMaintenanceId, OnboardingStatus.COMPLETED);
            if (alreadyOnboarded) {
                return emptyResult("This exact file has already been successfully onboarded for this GL/module. Skipping duplicate.");
            }

            batchId = onboardingBatchTracker.start(
                    file.getOriginalFilename(), fileHash, fileBytes,
                    file.getContentType(), moduleType, glMaintenance);
        }

        try (Workbook workbook = StreamingReader.builder()
                .rowCacheSize(500)
                .bufferSize(65536)
                .open(file.getInputStream())) {

            Sheet sheet = workbook.getSheetAt(0);
            Iterator<Row> rowIterator = sheet.iterator();

            if (!rowIterator.hasNext()) {
                if (saveToDb) onboardingBatchTracker.fail(batchId, "File has no rows");
                return emptyResult("File has no rows");
            }

            // ── Locate header 
            Map<String, Integer> columnMap = null;
            int currentRowNum = 0;

            while (rowIterator.hasNext()) {
                Row candidate = rowIterator.next();
                currentRowNum++;
                Map<String, Integer> candidateMap = buildColumnIndexMap(candidate);
                boolean hasAmountColumns = candidateMap.containsKey("amount")
                        || candidateMap.containsKey("dr amount")
                        || candidateMap.containsKey("cr amount");
                if (candidateMap.containsKey("date") && hasAmountColumns) {
                    columnMap = candidateMap;
                    break;
                }
            }

            if (columnMap == null) {
                String msg = "Could not locate valid header (AMOUNT and DATE) rows in the uploaded file";
                if (saveToDb) onboardingBatchTracker.fail(batchId, msg);
                return emptyResult(msg);
            }

            // ── Column indexes 
            final Integer valueDateIdx   = columnMap.get("value date");
            final Integer dateIdx        = getColumnIndex(columnMap, "date", "recon date", "recon_date");
            final Integer amountIdx      = getColumnIndex(columnMap, "amount", "tran_amount");
            final Integer drAmountIdx    = getColumnIndex(columnMap, "dr amount", "dr_amount", "debit", "debit amount");
            final Integer crAmountIdx    = getColumnIndex(columnMap, "cr amount", "cr_amount", "credit", "credit amount");
            final Integer drCrIdx        = columnMap.get("dr/cr");
            final Integer sourceIdx      = columnMap.get("source");
            final Integer refIdx         = getColumnIndex(columnMap, "ref", "ref.no.", "ref no", "reference",
                    "flex ref no", "flex ref.no.", "instrument_code", "instrument code", "LOAN ACC");
            final Integer particularIdx  = getColumnIndex(columnMap, "narration", "remarks", "trans particulars",
                    "description", "particulars");
            final Integer cardNoIdx      = columnMap.get("card no");
            final Integer extraDetailsIdx= getColumnIndex(columnMap, "extra_details", "extra details",
                    "tranparticular2", "details");
            final Integer tranIdx        = getColumnIndex(columnMap, "tran id", "tran_id", "tranid");
            final Integer tranRefNoIdx   = getColumnIndex(columnMap, "trn ref no", "trn_ref_no", "tranrefno");
            final Integer paymentTrackingIdx = getColumnIndex(columnMap, "payment tracking id",
                    "payment_tracking_id", "paymentTrackingId");
            final Integer branchIdx      = getColumnIndex(columnMap, "branch", "branch code");
            final Integer currencyIdx    = columnMap.get("currency");
            final Integer accountNumberIdx = getColumnIndex(columnMap, "account number", "account_number", "acct no", "acct_no");

            // ── Batch structures 
            List<Object[]> batchArgs = new ArrayList<>(BATCH_SIZE);
            Date processedDate = new Date();
            final long glId = glMaintenance.getId();
            final long moduleId = moduleType.getId();

            while (rowIterator.hasNext()) {
                Row row = rowIterator.next();
                currentRowNum++;

                String rawDate   = dateIdx != null ? getCellRawString(row.getCell(dateIdx)) : null;
                String rawNarr   = particularIdx != null ? getString(row.getCell(particularIdx)) : null;
                String rawRef    = refIdx != null ? getCellDisplayString(row.getCell(refIdx)) : null;
                String rawDrAmount = drAmountIdx != null ? getCellRawString(row.getCell(drAmountIdx)) : null;
                String rawCrAmount = crAmountIdx != null ? getCellRawString(row.getCell(crAmountIdx)) : null;
                String rawAmount = amountIdx != null ? getCellRawString(row.getCell(amountIdx))
                        : (rawDrAmount != null ? rawDrAmount : rawCrAmount);

                BigDecimal drAmount = drAmountIdx != null ? getDecimal(row.getCell(drAmountIdx)) : null;
                BigDecimal crAmount = crAmountIdx != null ? getDecimal(row.getCell(crAmountIdx)) : null;

                boolean hasDr = drAmount != null && drAmount.compareTo(BigDecimal.ZERO) != 0;
                boolean hasCr = crAmount != null && crAmount.compareTo(BigDecimal.ZERO) != 0;

                BigDecimal parsedAmount;
                String derivedTranType;

                if (hasDr && hasCr) {
                    skippedRows.add(new SkippedRow(currentRowNum, SkipReason.AMBIGUOUS_DR_CR,
                            rawDate, rawAmount, rawNarr, rawRef,
                            "Both DR AMOUNT (" + drAmount.toPlainString() + ") and CR AMOUNT (" +
                                    crAmount.toPlainString() + ") populated — MUST INVESTIGATE"));
                    log.warn("Row {} skipped [AMBIGUOUS_DR_CR] dr='{}' cr='{}' raw_date='{}' narration='{}' ref='{}' — INVESTIGATE",
                            currentRowNum, drAmount, crAmount, rawDate, rawNarr, rawRef);
                    continue;
                } else if (hasDr) {
                    parsedAmount = drAmount.abs();
                    derivedTranType = drAmount.signum() < 0 ? "C" : "D";
                } else if (hasCr) {
                    parsedAmount = crAmount.abs();
                    derivedTranType = crAmount.signum() < 0 ? "D" : "C";
                } else if (amountIdx != null) {
                    BigDecimal fallbackAmount = getDecimal(row.getCell(amountIdx));
                    if (fallbackAmount == null || fallbackAmount.compareTo(BigDecimal.ZERO) == 0) {
                        if (!isRowBlank(row)) {
                            skippedRows.add(new SkippedRow(currentRowNum, SkipReason.NULL_OR_ZERO_AMOUNT,
                                    rawDate, rawAmount, rawNarr, rawRef, "No valid amount — nothing to insert"));

                            log.warn("Row {} skipped [NO_AMOUNT] raw_date='{}' raw_amount='{}' narration='{}' ref='{}'",
                                    currentRowNum, rawDate, rawAmount, rawNarr, rawRef);
                        }
                        continue;
                    }
                    String drCrFlag = drCrIdx != null ? getString(row.getCell(drCrIdx)) : null;
                    parsedAmount = fallbackAmount.abs();
                    derivedTranType = ("D".equalsIgnoreCase(drCrFlag) || fallbackAmount.signum() < 0) ? "D" : "C";
                } else {
                    if (!isRowBlank(row)) {
                        skippedRows.add(new SkippedRow(currentRowNum, SkipReason.NULL_OR_ZERO_AMOUNT,
                                rawDate, rawAmount, rawNarr, rawRef, "No valid DR/CR amount — nothing to insert"));
                    }
                    continue;
                }

                Date reconDate = dateIdx != null ? getDate(row.getCell(dateIdx)) : null;
                if (reconDate == null) {
                    // Is there actually a raw date value on the cell (even if unparseable)?
                    boolean rawDatePresent = rawDate != null
                            && !rawDate.isBlank()
                            && !rawDate.equalsIgnoreCase("null")
                            && !"-".equals(rawDate.trim());

                    if (rawDatePresent) {
                        // Date cell had a value but its format was not recognised.
                        // Do NOT skip — keep the transaction and fall back to today's date
                        // as the recon_date so it still gets onboarded (preview + save).
                        reconDate = new Date();
                        log.warn("Row {} [UNPARSED_DATE] raw_date='{}' — keeping transaction with fallback recon_date='{}' (amount={})",
                                currentRowNum, rawDate, reconDate, parsedAmount.toPlainString());
                    } else {
                        // Truly empty date — still skip.
                        skippedRows.add(new SkippedRow(currentRowNum, SkipReason.NULL_DATE,
                                rawDate, rawAmount, rawNarr, rawRef,
                                "MUST INVESTIGATE — amount=" + parsedAmount.toPlainString() +
                                        " present but no date could be parsed for this row"));

                        log.warn("Row {} skipped [NO_DATE] *** HAS VALID AMOUNT={} *** raw_date='{}' narration='{}' ref='{}'",
                                currentRowNum, parsedAmount.toPlainString(), rawDate, rawNarr, rawRef);
                        continue;
                    }
                }

                Date valueDate = valueDateIdx != null ? getDate(row.getCell(valueDateIdx)) : null;
                String sourceVal = sourceIdx != null ? getString(row.getCell(sourceIdx)) : null;
                String cardNo = cardNoIdx != null ? getString(row.getCell(cardNoIdx)) : null;
                String extraDetails = extraDetailsIdx != null ? getString(row.getCell(extraDetailsIdx)) : null;
                String tranId = tranIdx != null ? getString(row.getCell(tranIdx)) : null;
                String tranRefNo = tranRefNoIdx != null ? getString(row.getCell(tranRefNoIdx)) : null;
                String paymentTrackingId = paymentTrackingIdx != null ? getString(row.getCell(paymentTrackingIdx)) : null;
                String branch = branchIdx != null ? helperMethods.formatBranch(getString(row.getCell(branchIdx))) : null;
                String currency = currencyIdx != null ? getString(row.getCell(currencyIdx)) : null;
                String accountNumber = accountNumberIdx != null ? getString(row.getCell(accountNumberIdx)) : null;
                String uniqueRef = UUID.randomUUID().toString();

                SourceType source = resolveSource(sourceVal, derivedTranType);

                // Build argument array for JDBC batch
                Object[] args = new Object[] {
                        reconDate,                                          // 1  recon_date
                        valueDate,                                          // 2  value_date
                        rawRef,                                             // 3  rrn
                        rawNarr,                                            // 4  tran_particular
                        glId,                                               // 5  gl_maintenance_id
                        moduleId,                                           // 6  module_type_id
                        CONSTANTS.EXCEPTION,                                // 7  status
                        processedDate,                                      // 8  processed_date
                        cardNo,                                             // 9  card_number
                        reconDate,                                          // 10 tran_date
                        extraDetails,                                       // 11 tran_particular2
                        tranId,
                        tranRefNo,                                             // 12 tran_id
                        paymentTrackingId,                                  // 13 payment_tracking_id
                        branch,                                             // 14 branch
                        currency,                                           // 15 transaction_currency
                        derivedTranType,                                    // 16 tran_type
                        parsedAmount,                                       // 17 tran_amount
                        parsedAmount,                                       // 18 total_amount
                        parsedAmount,                                       // 19 original_amount
                        source != null ? source.name() : null,              // 20 source
                        Boolean.FALSE,                                      // 21 is_verified
                        uniqueRef,
                        accountNumber
                };


                String[] columnNames = {
                        "recon_date",
                        "value_date",
                        "rrn",
                        "tran_particular",
                        "gl_maintenance_id",
                        "module_type_id",
                        "status",
                        "processed_date",
                        "card_number",
                        "tran_date",
                        "tran_particular2",
                        "tran_id",
                        "trn_ref_no",
                        "payment_tracking_id",
                        "branch",
                        "transaction_currency",
                        "tran_type",
                        "tran_amount",
                        "total_amount",
                        "original_amount",
                        "source",
                        "is_verified",
                        "unique_ref",
                        "account_number"
                };

                logOversizedExcelRow(row, args, columnNames);

                batchArgs.add(args);
                totalCount++;

                if ("D".equals(derivedTranType)) {
                    totalDebit = totalDebit.add(parsedAmount);
                } else {
                    totalCredit = totalCredit.add(parsedAmount);
                }

                // Flush batch
                if (saveToDb && batchArgs.size() >= BATCH_SIZE) {
                    insertBatch(batchArgs);
                    batchArgs.clear();
                    log.debug("Flushed batch, total so far: {}", totalCount);
                }
            }

            // Final batch
            if (saveToDb && !batchArgs.isEmpty()) {
                insertBatch(batchArgs);
            }

            if (totalCount == 0) {
                if (saveToDb) onboardingBatchTracker.fail(batchId, "No valid transactions found in the uploaded file");
                return emptyResult("No valid transactions found in the uploaded file");
            }

            if (saveToDb) {
                onboardingBatchTracker.complete(batchId, totalCount, totalDebit, totalCredit);
            }

            if (!skippedRows.isEmpty()) {
                log.info("Import complete. {} rows inserted, {} rows skipped", totalCount, skippedRows.size());
                // Optionally limit logging of individual skipped rows for very large files
                skippedRows.stream().limit(50).forEach(s ->
                        log.info(" → Row {} [{}] date='{}' amount='{}' | {}",
                                s.getRowNumber(), s.getReason(), s.getRawDate(), s.getRawAmount(),
                                s.getPotentiallyValid()));
            }

        } catch (Exception e) {
            log.error("Error processing transaction file", e);
            
            if (saveToDb && batchId != null) {
                String reason = e.getMessage();
                if (reason != null && reason.length() > 250) {
                    reason = reason.substring(0, 250);
                }
                onboardingBatchTracker.fail(batchId, reason);
            }

            return emptyResult(saveToDb
                    ? "Failed to save transactions: " + e.getMessage()
                    : "Records could not be previewed: " + e.getMessage());
        }

        String resultMessage = saveToDb ? "Transactions saved successfully" : "Records successfully previewed";
        return new TransactionUploadSummary(
                totalCount, totalDebit, totalCredit,
                totalCredit.subtract(totalDebit),
                resultMessage,
                skippedRows
        );
    }


   private void insertBatch(List<Object[]> batchArgs) {
        if (batchArgs.isEmpty()) return;

        final String sql = """
                INSERT INTO transactions (
                    id, recon_date, value_date, rrn, tran_particular,
                    gl_maintenance_id, module_type_id, status, processed_date,
                    card_number, tran_date, tran_particular2, tran_id, trn_ref_no,
                    payment_tracking_id, branch, transaction_currency, tran_type,
                    tran_amount, total_amount, original_amount, source,
                    is_verified, unique_ref, account_number
                ) VALUES (
                    nextval('transactions_seq'),
                    ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?,
                    ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?
                )
                """;

        jdbcTemplate.batchUpdate(sql, batchArgs);
    }



    private String computeSha256(byte[] data) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(data);
            StringBuilder sb = new StringBuilder();
            for (byte b : hash) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }

    
    private TransactionUploadSummary emptyResult(String message) {
        return new TransactionUploadSummary(0, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, message, List.of());
    }

    private boolean isRowBlank(Row row) {
        for (Cell cell : row) {
            String v = getCellRawString(cell);
            if (v != null && !v.isBlank()) return false;
        }
        return true;
    }

    private String getCellRawString(Cell cell) {
        if (cell == null) return null;
        return switch (cell.getCellType()) {
            case STRING  -> cell.getStringCellValue();
            case NUMERIC -> String.valueOf(cell.getNumericCellValue());
            case BOOLEAN -> String.valueOf(cell.getBooleanCellValue());
            case FORMULA -> cell.getCellFormula();
            default      -> null;
        };
    }

    private SourceType resolveSource(String sourceVal, String tranType) {
        if (sourceVal == null || sourceVal.isBlank()) {
            return "C".equalsIgnoreCase(tranType) ? SourceType.SOURCE : SourceType.DESTINATION;
        }

        return switch (sourceVal.toLowerCase()) {
            case "core", "source", "core banking" -> SourceType.SOURCE;
            case "statement", "destination"       -> SourceType.DESTINATION;
            default -> "C".equalsIgnoreCase(tranType) ? SourceType.SOURCE : SourceType.DESTINATION;
        };
    }

     


    private Map<String, Integer> buildColumnIndexMap(Row headerRow) {
        Map<String, Integer> map = new HashMap<>();
        for (Cell cell : headerRow) {
            String header = getString(cell); // ← reuses the fixed getString above
            if (header != null && !header.isBlank()) {
                map.put(header.toLowerCase().trim(), cell.getColumnIndex());
            }
        }
        return map;
    }


    private Integer getColumnIndex(Map<String, Integer> columnMap, String... candidates) {
        for (String key : candidates) {
            Integer idx = columnMap.get(key.toLowerCase().trim());
            if (idx != null) return idx;
        }
        return null;
    }


    /**
     * Improved date parser that gracefully handles empty or invalid cells.
     * Returns null when the cell has no value at all. When the cell HAS a value
     * but no known format matches, the caller decides whether to fall back to
     * today's date (see importTransactions) so valid transactions are not lost.
     */
    private Date getDate(Cell cell) {
        if (cell == null) return null;

        // Excel native date cell
        if (cell.getCellType() == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) {
            return cell.getDateCellValue();
        }

        // Extract raw string WITHOUT calling setCellType
        String val = switch (cell.getCellType()) {
            case STRING  -> cell.getStringCellValue().trim();
            case NUMERIC -> String.valueOf((long) cell.getNumericCellValue());
            default      -> null;
        };

        if (val == null || val.isEmpty() || val.equalsIgnoreCase("null") || val.equals("-")) {
            return null;
        }

        for (DateTimeFormatter fmt : DATE_FORMATTERS) {
            try {
                LocalDate d = LocalDateTime.parse(val, fmt).toLocalDate();
                return Date.from(d.atStartOfDay(ZoneId.systemDefault()).toInstant());
            } catch (Exception ignored) {}

            try {
                LocalDate d = LocalDate.parse(val, fmt);
                return Date.from(d.atStartOfDay(ZoneId.systemDefault()).toInstant());
            } catch (Exception ignored) {}
        }

        // Common compact numeric date e.g. 20231015
        if (val.matches("\\d{8}")) {
            try {
                LocalDate d = LocalDate.parse(val, DateTimeFormatter.ofPattern("yyyyMMdd"));
                return Date.from(d.atStartOfDay(ZoneId.systemDefault()).toInstant());
            } catch (Exception ignored) {}
        }

        log.warn("Unrecognized date format: '{}'. Caller will decide fallback.", val);
        return null;
    }
 



    private String getString(Cell cell) {
        if (cell == null) return null;

        return switch (cell.getCellType()) {
            case STRING  -> cell.getStringCellValue().trim();
            case NUMERIC -> {
                if (DateUtil.isCellDateFormatted(cell)) yield null;
                double d = cell.getNumericCellValue();
                // Avoid "111686514.0" — return as long when it's a whole number
                yield (d == Math.floor(d) && !Double.isInfinite(d))
                        ? String.valueOf((long) d)
                        : String.valueOf(d);
            }
            case BOOLEAN -> String.valueOf(cell.getBooleanCellValue());
            case FORMULA -> {
                try { yield cell.getStringCellValue().trim(); }
                catch (Exception e) {
                    try { yield String.valueOf((long) cell.getNumericCellValue()); }
                    catch (Exception ex) { yield null; }
                }
            }
            default -> null;
        };
    }

    private BigDecimal getDecimal(Cell cell) {
        if (cell == null) return BigDecimal.ZERO;

        return switch (cell.getCellType()) {
            case NUMERIC -> BigDecimal.valueOf(cell.getNumericCellValue());
            case STRING  -> {
                String val = cell.getStringCellValue().replace(",", "").trim();
                if (val.isEmpty() || val.equals("-")) yield BigDecimal.ZERO;
                // Accounting-style negatives: "(500)" means -500
                if (val.startsWith("(") && val.endsWith(")")) {
                    val = "-" + val.substring(1, val.length() - 1).trim();
                }
                try { yield new BigDecimal(val); }
                catch (Exception e) { yield BigDecimal.ZERO; }
            }
            default -> BigDecimal.ZERO;
        };
    }


}