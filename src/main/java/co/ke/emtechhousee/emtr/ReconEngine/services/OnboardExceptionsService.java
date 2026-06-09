package co.ke.emtechhousee.emtr.ReconEngine.services;

import co.ke.emtechhousee.emtr.ReconEngine.dtos.TransactionUploadSummary;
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

@Service
@RequiredArgsConstructor
@Transactional
@Slf4j
public class OnboardExceptionsService {

    private final TransactionsRepository transactionsRepository;
    private final GlMaintenanceRepository glMaintenanceRepository;
    private final ModuleTypeRepo moduleTypeRepository;
    private final ModuleSessionRepository moduleSessionRepository;
    private static final int BATCH_SIZE = 10000;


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

    public TransactionUploadSummary importTransactions(
            MultipartFile file, Long moduleTypeId, Long glMaintenanceId, boolean saveToDb) {

        AtomicReference<BigDecimal> totalDebit  = new AtomicReference<>(BigDecimal.ZERO);
        AtomicReference<BigDecimal> totalCredit = new AtomicReference<>(BigDecimal.ZERO);
        int totalCount = 0;


        GlMaintenance glMaintenance = glMaintenanceRepository.findById(glMaintenanceId)
                .orElseThrow(() -> new ResourceNotFoundException("GL Maintenance not found: " + glMaintenanceId));
        ModuleType moduleType = moduleTypeRepository.findById(moduleTypeId)
                .orElseThrow(() -> new ResourceNotFoundException("Module Type not found: " + moduleTypeId));

        try (Workbook workbook = StreamingReader.builder()   // ← SXSSFReader; no full DOM load
                    .rowCacheSize(200)                       //   keep only 200 rows in memory
                    .bufferSize(8192)
                    .open(file.getInputStream())) {

            Sheet sheet = workbook.getSheetAt(0);
            Iterator<Row> rowIterator = sheet.iterator();

            if (!rowIterator.hasNext()) {
                return emptyResult(saveToDb, "File has no rows");
            }

            //Row headerRow = rowIterator.next();
            //Map<String, Integer> columnMap = buildColumnIndexMap(headerRow);

            Map<String, Integer> columnMap = null;

            while (rowIterator.hasNext()) {
                Row candidate = rowIterator.next();
                Map<String, Integer> candidateMap = buildColumnIndexMap(candidate);

                // Stop as soon as we find a row that has at least "date" AND "amount"
                if (candidateMap.containsKey("date") && candidateMap.containsKey("amount")) {
                    columnMap = candidateMap;
                    break;
                }
            }

            if (columnMap == null) {
                return emptyResult(saveToDb, "Could not locate header row in the uploaded file");
            }

            final Integer valueDateIdx      = columnMap.get("value date");
            final Integer dateIdx           = columnMap.get("date");
            final Integer amountIdx         = columnMap.get("amount");
            final Integer drCrIdx           = columnMap.get("dr/cr");
            final Integer sourceIdx         = columnMap.get("source");
            final Integer refIdx            = getColumnIndex(columnMap, "ref", "ref.no.", "ref no", "reference");
            final Integer particularIdx     = getColumnIndex(columnMap, "narration", "remarks",
                                                              "trans particulars", "description", "particulars");
            final Integer cardNoIdx         = columnMap.get("card no");
            final Integer extraDetailsIdx   = getColumnIndex(columnMap, "extra_details", "extra details", "tranparticular2", "details");
            final Integer tranIdx           = getColumnIndex(columnMap, "tran id", "trn ref no");

            List<Transactions> batch    = new ArrayList<>(BATCH_SIZE);
            Date processedDate          = new Date(); // same timestamp for the whole import

            while (rowIterator.hasNext()) {
                Row row = rowIterator.next();

                Date reconDate = dateIdx != null ? getDate(row.getCell(dateIdx)) : null;
                if (reconDate == null) continue;

                BigDecimal rawAmount = amountIdx != null ? getDecimal(row.getCell(amountIdx)) : null;
                if (rawAmount == null || rawAmount.compareTo(BigDecimal.ZERO) == 0) continue;

                Date    valueDate  = valueDateIdx != null ? getDate(row.getCell(valueDateIdx)) : null;
                String  drCr       = drCrIdx      != null ? getString(row.getCell(drCrIdx))    : null;
                String  sourceVal  = sourceIdx    != null ? getString(row.getCell(sourceIdx))   : null;
                String  cardNo     = cardNoIdx    != null ? getString(row.getCell(cardNoIdx))   : null;
                String  extraDetails = extraDetailsIdx != null ? getString(row.getCell(extraDetailsIdx))  : null;
                String  tranId = tranIdx != null ? getString(row.getCell(tranIdx))  : null;


                Transactions tx = new Transactions();
                tx.setReconDate(reconDate);
                tx.setValueDate(valueDate);
                tx.setRrn(refIdx        != null ? getString(row.getCell(refIdx))        : null);
                tx.setTranParticular(particularIdx != null ? getString(row.getCell(particularIdx)) : null);
                tx.setGlMaintenance(glMaintenance);
                tx.setModuleType(moduleType);
                tx.setStatus(CONSTANTS.EXCEPTION);
                tx.setProcessedDate(processedDate);
                tx.setCardNumber(cardNo);
                tx.setTranDate(reconDate);
                tx.setTranParticular2(extraDetails);
                tx.setTranId(tranId);

                // DR / CR logic
                if ("D".equalsIgnoreCase(drCr) || rawAmount.signum() < 0) {
                    BigDecimal amount = rawAmount.abs();
                    tx.setTranType("D");
                    tx.setTranAmount(amount);
                    tx.setTotalAmount(amount);
                    totalDebit.updateAndGet(d -> d.add(amount));
                } else {
                    BigDecimal amount = rawAmount.abs();
                    tx.setTranType("C");
                    tx.setTranAmount(amount);
                    tx.setTotalAmount(amount);
                    totalCredit.updateAndGet(c -> c.add(amount));
                }

                // Source logic
                tx.setSource(resolveSource(sourceVal, tx.getTranType()));

                batch.add(tx);
                totalCount++;

                // ── 4. Flush in fixed-size batches ─────────────────
                if (saveToDb && batch.size() >= BATCH_SIZE) {
                    transactionsRepository.saveAll(batch);
                    batch.clear();
                }
            }

            if (totalCount == 0) {
                return emptyResult(saveToDb, "No valid transactions found in the uploaded file");
            }

            // Flush remaining rows
            if (saveToDb && !batch.isEmpty()) {
                transactionsRepository.saveAll(batch);
            }

        } catch (Exception e) {
            log.error("Error processing transaction file", e);
            return emptyResult(saveToDb,
                    saveToDb ? "Failed to save transactions: " + e.getMessage()
                             : "Records could not be previewed: " + e.getMessage());
        }

        BigDecimal debit  = totalDebit.get();
        BigDecimal credit = totalCredit.get();
       
        return new TransactionUploadSummary(
                totalCount,  
                debit,
                credit,
                credit.subtract(debit),
                saveToDb ? "Transactions saved successfully" : "Records successfully previewed"
        );
    }


    private SourceType resolveSource(String sourceVal, String tranType) {
        if (sourceVal == null) {
            return "D".equals(tranType) ? SourceType.SOURCE : SourceType.DESTINATION;
        }

        return switch (sourceVal.toLowerCase()) {
            case "core", "source", "core banking" -> SourceType.SOURCE;
            case "statement", "destination"       -> SourceType.DESTINATION;
            default -> "D".equals(tranType) ? SourceType.SOURCE : SourceType.SOURCE;
        };
    }

    private TransactionUploadSummary emptyResult(boolean saveToDb, String message) {
        return new TransactionUploadSummary(0, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, message);
    }


    public byte[] buildTemplate() throws IOException {

        XSSFWorkbook wb = new XSSFWorkbook(); // use XSSFWorkbook directly, not Workbook
        XSSFSheet sheet = wb.createSheet("Exception Onboarding");

        // ── Styles ───────────────────────────────────────────────────────────
        XSSFCellStyle headerStyle  = createHeaderStyle(wb);
        XSSFCellStyle dataStyle    = createDataStyle(wb, "FFFFFF");
        XSSFCellStyle dataAltStyle = createDataStyle(wb, "F2F2F2");

        // ── Column widths ────────────────────────────────────────────────────
        int[] widths = {14, 24, 26, 14, 44, 14, 16, 16, 14};
        for (int i = 0; i < widths.length; i++) {
            sheet.setColumnWidth(i, widths[i] * 256);
        }

        String[] headers = {
                "DATE", "REF (RRN)", "TRAN ID",
                "NARRATION", "AMOUNT", "SESSION ID"
        };

        Object[][] sections = {
                {"SOURCE — DEBITS (D)  |  Amounts positive  |  SESSION ID optional",      "1A3C5E"},
                {"SOURCE — CREDITS (C)  |  Amounts positive  |  SESSION ID optional",     "1B998B"},
                {"DESTINATION — DEBITS (D)  |  TRAN ID recommended  |  SESSION ID optional",  "7D3C98"},
                {"DESTINATION — CREDITS (C)  |  TRAN ID recommended  |  SESSION ID optional", "C0392B"},
        };

        int rowNum = 0;

        for (Object[] sec : sections) {
            String label    = (String) sec[0];
            String hexColor = (String) sec[1];

            XSSFCellStyle sectionStyle = createSectionStyle(wb, hexColor);

            // Section banner row
            XSSFRow secRow = sheet.createRow(rowNum++);
            secRow.setHeightInPoints(16);
            for (int c = 0; c < 9; c++) {
                XSSFCell cell = secRow.createCell(c);
                cell.setCellStyle(sectionStyle);
                if (c == 0) cell.setCellValue(label);
            }
            sheet.addMergedRegion(new CellRangeAddress(rowNum - 1, rowNum - 1, 0, 8));

            // Column header row
            XSSFRow hdrRow = sheet.createRow(rowNum++);
            hdrRow.setHeightInPoints(18);
            for (int c = 0; c < headers.length; c++) {
                XSSFCell hc = hdrRow.createCell(c);
                hc.setCellValue(headers[c]);
                hc.setCellStyle(headerStyle);
            }

            // 50 data rows
            for (int i = 0; i < 50; i++) {
                XSSFRow dr = sheet.createRow(rowNum++);
                dr.setHeightInPoints(14);
                XSSFCellStyle rowStyle = (i % 2 == 0) ? dataStyle : dataAltStyle;
                for (int c = 0; c < 9; c++) {
                    dr.createCell(c).setCellStyle(rowStyle);
                }
            }

            // Gap row
            XSSFRow gap = sheet.createRow(rowNum++);
            gap.setHeightInPoints(8);
        }

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        wb.write(out);
        wb.close();
        return out.toByteArray();
    }


    public TransactionUploadSummary onboardExceptionsFromTemplate(MultipartFile file, Long moduleTypeId, Long glMaintenanceId, boolean saveToDb,
                                                                  String dateFormat) {

        if (dateFormat == null || dateFormat.isBlank()) {
            throw new RuntimeException("dateFormat is required. E.g. dd/MM/yyyy");
        }

        BigDecimal totalDebit  = BigDecimal.ZERO;
        BigDecimal totalCredit = BigDecimal.ZERO;
        List<Transactions> collected = new ArrayList<>();

        // ── Resolve GL and ModuleType ONCE from params — not from Excel ──────
        GlMaintenance glMaintenance = glMaintenanceRepository.findById(glMaintenanceId)
                .orElseThrow(() -> new ResourceNotFoundException("GL Maintenance not found: " + glMaintenanceId));
        ModuleType moduleType = moduleTypeRepository.findById(moduleTypeId)
                .orElseThrow(() -> new ResourceNotFoundException("Module Type not found: " + moduleTypeId));

        try (Workbook wb = WorkbookFactory.create(file.getInputStream())) {

            Sheet sheet = wb.getSheet("Exception Onboarding");
            if (sheet == null) throw new RuntimeException("Wrong template — sheet 'Exception Onboarding' not found.");

            Map<String, Integer> bannerRows = new LinkedHashMap<>();
            for (int i = 0; i <= sheet.getLastRowNum(); i++) {
                Row row = sheet.getRow(i);
                if (row == null) continue;
                String val = getString(row.getCell(0));
                if (val == null) continue;
                if (val.startsWith("SOURCE — DEBITS"))       bannerRows.put("SD", i);
                if (val.startsWith("SOURCE — CREDITS"))      bannerRows.put("SC", i);
                if (val.startsWith("DESTINATION — DEBITS"))  bannerRows.put("DD", i);
                if (val.startsWith("DESTINATION — CREDITS")) bannerRows.put("DC", i);
            }

            if (bannerRows.size() != 4) {
                throw new RuntimeException("Template structure invalid — could not find all 4 section headers.");
            }

            List<Integer> starts  = new ArrayList<>(bannerRows.values());
            String[]      types   = {"D", "C", "D", "C"};
            SourceType[]  sources = {SourceType.SOURCE, SourceType.SOURCE,
                    SourceType.DESTINATION, SourceType.DESTINATION};

            for (int s = 0; s < 4; s++) {
                int dataStart = starts.get(s) + 2;
                int dataEnd   = (s < 3) ? starts.get(s + 1) - 1 : sheet.getLastRowNum();

                collected.addAll(readSection(
                        sheet, dataStart, dataEnd,
                        types[s], sources[s],
                        dateFormat, glMaintenance, moduleType));  // ← pass both here
            }

        } catch (Exception e) {
            throw new RuntimeException("Failed to read template: " + e.getMessage());
        }

        if (collected.isEmpty()) {
            throw new RuntimeException("No valid records found. Ensure REF and AMOUNT are filled.");
        }

        List<String> incomingRrns = collected.stream()
                .map(Transactions::getRrn).filter(Objects::nonNull)
                .distinct().collect(Collectors.toList());

        Set<String> existingRrns = incomingRrns.isEmpty()
                ? Collections.emptySet()
                : new HashSet<>(transactionsRepository.findExistingRrns(incomingRrns));

        List<Transactions> newOnly = collected.stream()
                .filter(t -> !existingRrns.contains(t.getRrn()))
                .collect(Collectors.toList());

        for (Transactions t : newOnly) {
            if ("D".equals(t.getTranType())) totalDebit  = totalDebit.add(t.getTranAmount());
            else                              totalCredit = totalCredit.add(t.getTranAmount());
        }

        if (saveToDb && !newOnly.isEmpty()) transactionsRepository.saveAll(newOnly);

        int skipped = collected.size() - newOnly.size();
        return new TransactionUploadSummary(
                newOnly.size(), totalDebit, totalCredit,
                totalCredit.subtract(totalDebit),
                saveToDb
                        ? String.format("Saved %d transactions. %d duplicate(s) skipped.", newOnly.size(), skipped)
                        : String.format("Preview: %d new, %d duplicate(s) skipped.", newOnly.size(), skipped));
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