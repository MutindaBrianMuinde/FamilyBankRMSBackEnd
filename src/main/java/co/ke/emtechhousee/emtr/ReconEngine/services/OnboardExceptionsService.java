package co.ke.emtechhousee.emtr.ReconEngine.services;

import co.ke.emtechhousee.emtr.ReconEngine.enums.SkipReason;
import co.ke.emtechhousee.emtr.ReconEngine.dtos.SkippedRow;
import co.ke.emtechhousee.emtr.ReconEngine.dtos.TransactionUploadSummary;

import co.ke.emtechhousee.emtr.ReconEngine.helperClasses.ReconHelperMethods;
import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.ReconEngine.repositories.TransactionsRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleSession;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleSessionRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.Utils.Consants.CONSTANTS;
import co.ke.emtechhousee.emtr.Utils.ReconMgt.Service.ReconMgtService;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;
import java.time.LocalDate;
import java.time.LocalDateTime;
import com.github.pjfanning.xlsx.StreamingReader;
import java.util.concurrent.atomic.AtomicReference;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;


@Service
@RequiredArgsConstructor
@Transactional
@Slf4j
public class OnboardExceptionsService {

    private final TransactionsRepository transactionsRepository;
    private final GlMaintenanceRepository glMaintenanceRepository;
    private final ModuleTypeRepo moduleTypeRepository;
    private final ModuleSessionRepository moduleSessionRepository;
    private static final int BATCH_SIZE = 1000;
    private final ReconHelperMethods helperMethods;
    private final ReconMgtService reconMgtService;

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

    public TransactionUploadSummary previewTransactions(MultipartFile file, Long moduleTypeId, Long glMaintenanceId) {
        return importTransactions(file, moduleTypeId, glMaintenanceId, false);
    }

    public TransactionUploadSummary saveTransactions(MultipartFile file, Long moduleTypeId, Long glMaintenanceId) {
        return importTransactions(file, moduleTypeId, glMaintenanceId, true);
    }

    public TransactionUploadSummary importTransactions(MultipartFile file, Long moduleTypeId, Long glMaintenanceId, boolean saveToDb) {

        BigDecimal totalDebit  = BigDecimal.ZERO;
        BigDecimal totalCredit = BigDecimal.ZERO;
        int totalCount = 0;

        List<SkippedRow> skippedRows = new ArrayList<>();
        // Every distinct reconDate a row landed on — onboarded exceptions carry no session, so
        // (glMaintenanceId, date) is the whole scope needed to refresh GLReconMgt.analytics.
        Set<Date> touchedReconDates = new HashSet<>();

        GlMaintenance glMaintenance = glMaintenanceRepository.findById(glMaintenanceId)
                .orElseThrow(() -> new ResourceNotFoundException("GL Maintenance not found: " + glMaintenanceId));
        ModuleType moduleType = moduleTypeRepository.findById(moduleTypeId)
                .orElseThrow(() -> new ResourceNotFoundException("Module Type not found: " + moduleTypeId));

        try (Workbook workbook = StreamingReader.builder()
                    .rowCacheSize(500)
                    .bufferSize(65536)
                    .open(file.getInputStream())) {

            Sheet sheet = workbook.getSheetAt(0);
            Iterator<Row> rowIterator = sheet.iterator();

            if (!rowIterator.hasNext()) {
                return emptyResult("File has no rows");
            }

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
                return emptyResult("Could not locate valid header(AMOUNT and DATE) rows in the uploaded file");
            }

            final Integer valueDateIdx       = columnMap.get("value date");
            final Integer dateIdx            = columnMap.get("date");
            final Integer amountIdx          = columnMap.get("amount");
            final Integer drAmountIdx        = getColumnIndex(columnMap, "dr amount", "dr_amount", "debit", "debit amount");
            final Integer crAmountIdx        = getColumnIndex(columnMap, "cr amount", "cr_amount", "credit", "credit amount");
            final Integer drCrIdx            = columnMap.get("dr/cr");
            final Integer sourceIdx          = columnMap.get("source");
            final Integer refIdx             = getColumnIndex(columnMap, "ref", "ref.no.", "ref no", "reference", "flex ref no", "flex ref.no.", "instrument_code", "instrument code", "LOAN ACC");
            final Integer particularIdx      = getColumnIndex(columnMap, "narration", "remarks", "trans particulars", "description", "particulars");
            final Integer cardNoIdx          = columnMap.get("card no");
            final Integer extraDetailsIdx    = getColumnIndex(columnMap, "extra_details", "extra details", "tranparticular2", "details");
            final Integer tranIdx            = getColumnIndex(columnMap, "tran id", "trn ref no");
            final Integer paymentTrackingIdx = getColumnIndex(columnMap, "payment tracking id", "payment_tracking_id", "paymentTrackingId");
            final Integer branchIdx          = getColumnIndex(columnMap, "branch", "branch code");
            final Integer currencyIdx        = columnMap.get("currency");

            // Rows with no parseable date fall back to the first valid date found in the file instead of being skipped.
            final Date fallbackReconDate = findFallbackReconDate(file, dateIdx);

            List<Transactions> batch = new ArrayList<>(BATCH_SIZE);
            Date processedDate = new Date();

            while (rowIterator.hasNext()) {
                Row row = rowIterator.next();
                currentRowNum++;

                String rawDate   = dateIdx       != null ? getCellRawString(row.getCell(dateIdx))   : null;
                String rawNarr   = particularIdx != null ? getString(row.getCell(particularIdx))    : null;
                String rawRef    = refIdx        != null ? getString(row.getCell(refIdx))           : null;

                String rawDrAmount = drAmountIdx != null ? getCellRawString(row.getCell(drAmountIdx)) : null;
                String rawCrAmount = crAmountIdx != null ? getCellRawString(row.getCell(crAmountIdx)) : null;
                String rawAmount   = amountIdx   != null ? getCellRawString(row.getCell(amountIdx))
                                                           : (rawDrAmount != null ? rawDrAmount : rawCrAmount);

                // ── GATE 1: Amount (DR/CR split columns, falling back to single AMOUNT column) ──
                BigDecimal drAmount = drAmountIdx != null ? getDecimal(row.getCell(drAmountIdx)) : null;
                BigDecimal crAmount = crAmountIdx != null ? getDecimal(row.getCell(crAmountIdx)) : null;

                boolean hasDr = drAmount != null && drAmount.compareTo(BigDecimal.ZERO) != 0;
                boolean hasCr = crAmount != null && crAmount.compareTo(BigDecimal.ZERO) != 0;

                BigDecimal parsedAmount;
                String derivedTranType;

                if (hasDr && hasCr) {
                    skippedRows.add(new SkippedRow(
                            currentRowNum, SkipReason.AMBIGUOUS_DR_CR,
                            rawDate, rawAmount, rawNarr, rawRef,
                            "Both DR AMOUNT (" + drAmount.toPlainString() + ") and CR AMOUNT (" + crAmount.toPlainString() + ") populated — MUST INVESTIGATE"));
                    log.warn("Row {} skipped [AMBIGUOUS_DR_CR] dr='{}' cr='{}' raw_date='{}' narration='{}' ref='{}' — INVESTIGATE",
                            currentRowNum, drAmount, crAmount, rawDate, rawNarr, rawRef);
                    continue;
                } else if (hasDr) {
                    // A negative under either split column is a reversal — flip its type,
                    // matching how the single-AMOUNT fallback below reads the sign.
                    parsedAmount = drAmount.abs();
                    derivedTranType = drAmount.signum() < 0 ? "C" : "D";
                } else if (hasCr) {
                    parsedAmount = crAmount.abs();
                    derivedTranType = crAmount.signum() < 0 ? "D" : "C";
                } else if (amountIdx != null) {
                    // Fallback: single AMOUNT column + DR/CR flag (legacy format)
                    BigDecimal fallbackAmount = getDecimal(row.getCell(amountIdx));
                    if (fallbackAmount == null || fallbackAmount.compareTo(BigDecimal.ZERO) == 0) {
                        if (!isRowBlank(row)) {
                            skippedRows.add(new SkippedRow(
                                    currentRowNum, SkipReason.NULL_OR_ZERO_AMOUNT,
                                    rawDate, rawAmount, rawNarr, rawRef,
                                    "No valid amount — nothing to insert"));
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
                        skippedRows.add(new SkippedRow(
                                currentRowNum, SkipReason.NULL_OR_ZERO_AMOUNT,
                                rawDate, rawAmount, rawNarr, rawRef,
                                "No valid DR/CR amount — nothing to insert"));
                        log.warn("Row {} skipped [NO_AMOUNT] raw_date='{}' dr='{}' cr='{}' narration='{}' ref='{}'",
                                currentRowNum, rawDate, drAmount, crAmount, rawNarr, rawRef);
                    }
                    continue;
                }

                // ── GATE 2: Date — fall back to the file's first valid date rather than skipping ──
                /*Date reconDate = dateIdx != null ? getDate(row.getCell(dateIdx)) : null;
                if (reconDate == null) {
                    if (fallbackReconDate == null) {
                        skippedRows.add(new SkippedRow(
                                currentRowNum, SkipReason.NULL_DATE,
                                rawDate, rawAmount, rawNarr, rawRef,
                                "MUST INVESTIGATE — amount=" + parsedAmount.toPlainString() + " present but no date could be parsed or found anywhere in the file"));
                        log.warn("Row {} skipped [NO_DATE] *** HAS VALID AMOUNT={} *** raw_date='{}' narration='{}' ref='{}' — no fallback date available in file",
                                currentRowNum, parsedAmount.toPlainString(), rawDate, rawNarr, rawRef);
                        continue;
                    }
                    reconDate = fallbackReconDate;
                    log.warn("Row {} has no valid date — defaulted to first record's date '{}'. raw_date='{}' narration='{}' ref='{}'",
                            currentRowNum, fallbackReconDate, rawDate, rawNarr, rawRef);
                }*/

                // ── GATE 2: Date — row MUST have its own parseable date, no fallback ──
                Date reconDate = dateIdx != null ? getDate(row.getCell(dateIdx)) : null;
                if (reconDate == null) {
                    skippedRows.add(new SkippedRow(
                            currentRowNum, SkipReason.NULL_DATE,
                            rawDate, rawAmount, rawNarr, rawRef,
                            "MUST INVESTIGATE — amount=" + parsedAmount.toPlainString() + " present but no date could be parsed for this row"));
                    log.warn("Row {} skipped [NO_DATE] *** HAS VALID AMOUNT={} *** raw_date='{}' narration='{}' ref='{}'",
                            currentRowNum, parsedAmount.toPlainString(), rawDate, rawNarr, rawRef);
                    continue;
                }

                Date   valueDate         = valueDateIdx    != null ? getDate(row.getCell(valueDateIdx))                    : null;
                String sourceVal         = sourceIdx       != null ? getString(row.getCell(sourceIdx))                     : null;
                String cardNo            = cardNoIdx       != null ? getString(row.getCell(cardNoIdx))                     : null;
                String extraDetails      = extraDetailsIdx != null ? getString(row.getCell(extraDetailsIdx))               : null;
                String tranId            = tranIdx         != null ? getString(row.getCell(tranIdx))                       : null;
                String paymentTrackingId = paymentTrackingIdx != null ? getString(row.getCell(paymentTrackingIdx))         : null;
                String branch            = branchIdx       != null ? helperMethods.formatBranch(getString(row.getCell(branchIdx))) : null;
                String currency          = currencyIdx     != null ? getString(row.getCell(currencyIdx))                   : null;


                Transactions tx = new Transactions();
                tx.setReconDate(reconDate);
                tx.setValueDate(valueDate);
                tx.setRrn(rawRef);
                tx.setTranParticular(rawNarr);
                tx.setGlMaintenance(glMaintenance);
                tx.setModuleType(moduleType);
                tx.setStatus(CONSTANTS.EXCEPTION);
                tx.setProcessedDate(processedDate);
                tx.setCardNumber(cardNo);
                tx.setTranDate(reconDate);
                tx.setTranParticular2(extraDetails);
                tx.setTranId(tranId);
                tx.setPaymentTrackingId(paymentTrackingId);
                tx.setBranch(branch);
                tx.setTransactionCurrency(currency);

                tx.setTranType(derivedTranType);
                tx.setTranAmount(parsedAmount);
                tx.setTotalAmount(parsedAmount);

                if ("D".equals(derivedTranType)) {
                    totalDebit = totalDebit.add(parsedAmount);
                } else {
                    totalCredit = totalCredit.add(parsedAmount);
                }

                tx.setSource(resolveSource(sourceVal, tx.getTranType()));

                batch.add(tx);
                totalCount++;
                if (saveToDb) {
                    touchedReconDates.add(reconDate);
                }

                // ── BATCH FLUSH — evicts session cache, keeps heap flat across 300k rows ──
                if (saveToDb && batch.size() >= BATCH_SIZE) {
                    transactionsRepository.saveAll(batch);
                    entityManager.flush();
                    entityManager.clear();
                    batch.clear();
                    log.debug("Flushed batch, total so far: {}", totalCount);
                }
            }

            if (!skippedRows.isEmpty()) {
                log.info("Import complete. {} rows inserted, {} rows skipped:", totalCount, skippedRows.size());
                skippedRows.forEach(s ->
                    log.info("  → Row {} [{}] date='{}' amount='{}' narration='{}' ref='{}' | {}",
                            s.getRowNumber(), s.getReason(),
                            s.getRawDate(), s.getRawAmount(),
                            s.getRawNarration(), s.getRawRef(),
                            s.getPotentiallyValid()));
            }

            if (totalCount == 0) {
                return emptyResult("No valid transactions found in the uploaded file");
            }

            // ── TAIL FLUSH — remaining rows that didn't fill a full batch ──
            if (saveToDb && !batch.isEmpty()) {
                transactionsRepository.saveAll(batch);
                entityManager.flush();
                entityManager.clear();
            }


        } catch (Exception e) {
            log.error("Error processing transaction file", e);
            return emptyResult(saveToDb ? "Failed to save transactions: " + e.getMessage()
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

    private TransactionUploadSummary emptyResult(String message) {
        return new TransactionUploadSummary(0, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, message, List.of());
    }

    /**
     * Scans the file for the first row with a parseable date, so rows missing a date can default to it
     * instead of being skipped. Re-opens its own stream since the main import loop consumes the file's
     * iterator forward-only and can't be rewound.
     */
    private Date findFallbackReconDate(MultipartFile file, Integer dateIdx) {
        if (dateIdx == null) {
            return null;
        }

        try (Workbook workbook = StreamingReader.builder()
                .rowCacheSize(500)
                .bufferSize(65536)
                .open(file.getInputStream())) {

            Sheet sheet = workbook.getSheetAt(0);
            for (Row row : sheet) {
                if (isRowBlank(row)) {
                    continue;
                }
                Date candidate = getDate(row.getCell(dateIdx));
                if (candidate != null) {
                    return candidate;
                }
            }
        } catch (Exception e) {
            log.warn("Failed to pre-scan file for a fallback recon date", e);
        }
        return null;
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

    private String buildValidityHint(String rawDate, String rawAmount) {
        boolean hasDate   = rawDate   != null && !rawDate.isBlank();
        boolean hasAmount = rawAmount != null && !rawAmount.isBlank();
        if (hasDate && hasAmount) return "POTENTIALLY VALID — date and amount both present but could not be parsed";
        if (hasDate)              return "Partial — has date but no amount";
        if (hasAmount)            return "Partial — has amount but no date";
        return "Blank row — safe to ignore";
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

     

    private Date parseDateWithFormat(Cell cell, String dateFormat) {
        if (cell == null) return null;

        if (cell.getCellType() == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) {
            return cell.getDateCellValue();
        }

        String raw = cell.toString().trim();
        if (raw.isEmpty()) return null;

        if (dateFormat != null && !dateFormat.isBlank()) {
            try {
                SimpleDateFormat sdf = new SimpleDateFormat(dateFormat.trim());
                sdf.setLenient(false);
                return sdf.parse(raw);
            } catch (ParseException e) {
                throw new IllegalArgumentException(
                        "Cannot parse date '" + raw + "' using format '" + dateFormat + "'. " +
                                "Check your dateFormat param or fix the data."
                );
            }
        }

        List<String> unambiguous = List.of(
                "yyyy-MM-dd",
                "dd-MMM-yyyy",
                "dd-MMM-yy",
                "d-MMM-yyyy",
                "yyyy/MM/dd"
        );

        for (String fmt : unambiguous) {
            try {
                SimpleDateFormat sdf = new SimpleDateFormat(fmt, Locale.ENGLISH);
                sdf.setLenient(false);
                return sdf.parse(raw);
            } catch (ParseException ignored) {}
        }

        throw new IllegalArgumentException(
                "Cannot parse date '" + raw + "'. " +
                        "Please supply a dateFormat param (e.g. dd/MM/yyyy or MM/dd/yyyy)."
        );
    }

  
    private int findHeaderRow(Sheet sheet) {
        for (int i = 0; i <= sheet.getLastRowNum(); i++) {
            Row row = sheet.getRow(i);
            if (row == null) continue;

            for (Cell cell : row) {
                if (cell != null && cell.getCellType() == CellType.STRING) {
                    String val = cell.getStringCellValue().trim().toLowerCase();
                    if ("date".equals(val) || "value date".equals(val)) {
                        return i;
                    }
                }
            }
        }
        throw new ResourceNotFoundException("File is not in the correct template - No 'Date' or 'Value Date' header found");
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

    
    private Date getDateFlexible(Row row, Integer valueDateIdx, Integer dateIdx) {
        // Priority 1: Value Date column
        if (valueDateIdx != null) {
            Date dateFromValueDate = getDate(row.getCell(valueDateIdx));
            if (dateFromValueDate != null) {
                return dateFromValueDate;
            }
        }

        // Priority 2: Regular Date column
        if (dateIdx != null) {
            return getDate(row.getCell(dateIdx));
        }

        return null; // No valid date found
    }

    /**
     * Improved date parser that gracefully handles empty or invalid cells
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

        log.warn("Unrecognized date format: '{}'. Skipping row.", val);
        return null;
    }
 


    private String getOptionalString(Row row, Map<String, Integer> map, String key) {
        Integer idx = map.get(key.toLowerCase());
        return idx == null ? null : getString(row.getCell(idx));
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

    private void setBorder(XSSFCellStyle style, BorderStyle bs, String hex) {
        XSSFColor color = new XSSFColor(hexToBytes(hex), new DefaultIndexedColorMap());
        style.setBorderLeft(bs);    style.setLeftBorderColor(color);
        style.setBorderRight(bs);   style.setRightBorderColor(color);
        style.setBorderTop(bs);     style.setTopBorderColor(color);
        style.setBorderBottom(bs);  style.setBottomBorderColor(color);
    }

    private byte[] hexToBytes(String hex) {
        return new byte[]{
                (byte) Integer.parseInt(hex.substring(0, 2), 16),
                (byte) Integer.parseInt(hex.substring(2, 4), 16),
                (byte) Integer.parseInt(hex.substring(4, 6), 16)
        };
    }

    private XSSFCellStyle createSectionStyle(XSSFWorkbook wb, String hexColor) {
        XSSFCellStyle style = wb.createCellStyle();
        applyFillColor(style, hexColor);                    // ← was commented out, now fixed

        XSSFFont font = wb.createFont();
        font.setBold(true);
        font.setFontName("Arial");
        font.setFontHeightInPoints((short) 9);
        font.setColor(new XSSFColor(hexToBytes("FFFFFF"), new DefaultIndexedColorMap()));
        style.setFont(font);

        style.setAlignment(HorizontalAlignment.LEFT);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        setBorder(style, BorderStyle.MEDIUM, "000000");
        return style;
    }

    private XSSFCellStyle createHeaderStyle(XSSFWorkbook wb) {
        XSSFCellStyle style = wb.createCellStyle();
        applyFillColor(style, "00B0F0");                    // ← was commented out, now fixed

        XSSFFont font = wb.createFont();
        font.setBold(true);
        font.setFontName("Arial");
        font.setFontHeightInPoints((short) 9);
        font.setColor(new XSSFColor(hexToBytes("FFFFFF"), new DefaultIndexedColorMap()));
        style.setFont(font);

        style.setAlignment(HorizontalAlignment.CENTER);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        style.setWrapText(true);
        setBorder(style, BorderStyle.MEDIUM, "000000");
        return style;
    }

    private XSSFCellStyle createDataStyle(XSSFWorkbook wb, String hexBg) {
        XSSFCellStyle style = wb.createCellStyle();
        applyFillColor(style, hexBg);                       // ← was commented out, now fixed

        XSSFFont font = wb.createFont();
        font.setFontName("Arial");
        font.setFontHeightInPoints((short) 9);
        style.setFont(font);

        style.setAlignment(HorizontalAlignment.LEFT);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        setBorder(style, BorderStyle.THIN, "AAAAAA");
        return style;
    }

    private void applyFillColor(XSSFCellStyle style, String hexColor) {
        byte[] rgb = hexToBytes(hexColor);
        XSSFColor color = new XSSFColor(rgb, new DefaultIndexedColorMap());
        style.setFillForegroundColor(color);   // ← NOT setFillForegroundColorColor
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
    }


    private List<Transactions> readSection(Sheet sheet, int dataStart, int dataEnd,
                                           String tranType, SourceType source,
                                           String dateFormat,
                                           GlMaintenance glMaintenance,
                                           ModuleType moduleType) {
        List<Transactions> result = new ArrayList<>();
        Map<Long, ModuleSession> sessionCache = new HashMap<>();

        for (int i = dataStart; i <= dataEnd; i++) {
            Row row = sheet.getRow(i);
            if (row == null) continue;

            String rrn = getString(row.getCell(1));
            BigDecimal amount = getDecimal(row.getCell(4));
            Long sessionId = getLong(row.getCell(5));
            if (rrn == null || rrn.isBlank()) continue;
            if (amount == null || amount.compareTo(BigDecimal.ZERO) == 0) continue;

            Transactions tx = new Transactions();
            tx.setReconDate(parseDateWithFormat(row.getCell(0), dateFormat));
            tx.setRrn(rrn);
            tx.setTranId(getString(row.getCell(2)));
//            tx.setSolId(getString(row.getCell(3)));
            tx.setTranParticular(getString(row.getCell(3)));
            tx.setTranAmount(amount.abs());
            tx.setTotalAmount(amount.abs());
            tx.setTranType(tranType);
            tx.setSource(source);
            tx.setGlMaintenance(glMaintenance);    // ← from endpoint param
            tx.setModuleType(moduleType);           // ← from endpoint param
            tx.setStatus(CONSTANTS.EXCEPTION);
            tx.setProcessedDate(new Date());
            tx.setIsVerified(false);

            // SESSION ID — optional, only link if filled
            if (sessionId != null) {
                ModuleSession session = sessionCache.computeIfAbsent(
                        sessionId,
                        id -> moduleSessionRepository.findById(id).orElse(null));
                if (session != null) tx.setSession(session);
            }

            result.add(tx);
        }
        return result;
    }


    private Long getLong(Cell cell) {
        if (cell == null) return null;
        try {
            if (cell.getCellType() == CellType.NUMERIC) {
                return (long) cell.getNumericCellValue();
            }
            String s = cell.toString().trim();
            return s.isEmpty() ? null : Long.parseLong(s);
        } catch (Exception e) {
            return null;
        }
    }
}