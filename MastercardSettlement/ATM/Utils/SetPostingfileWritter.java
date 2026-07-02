package co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.ATM.Utils;

import co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.ATM.Utils.config.*;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Settlement Posting File Writer - Generates ZIP file with posting files for each country.
 * Uses dynamic configuration from database for all queries and report lines.
 */
@Service
@Slf4j
public class SetPostingfileWritter {

    @Autowired
    private DynamicAnalyticsService analyticsService;

    @Autowired
    private ReportLineConfigRepository reportLineConfigRepository;

    // Column headers for posting files
    private static final String[] UPLOAD_HEADERS = {
        "GL Account", "Currency", "Amount", "Narration", "Value Date", "Entry Type"
    };

    /**
     * Generate ZIP file containing posting files for all countries.
     */
    public ByteArrayInputStream generatePostingZip(String date) throws IOException {
        log.info("Generating Mastercard Posting ZIP for date: {}", date);

        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        ZipOutputStream zipOut = new ZipOutputStream(bos);

        // Execute all queries and cache results
        Map<String, BigDecimal> analyticsData = analyticsService.executeAllQueries(date);
        log.info("Executed {} queries for analytics", analyticsData.size());

        // Build lineCode -> ReportLineConfig map for quick lookup
        List<ReportLineConfig> allConfigs = reportLineConfigRepository.findByShowInReportTrueAndActiveTrueOrderByDisplayOrder();
        Map<String, ReportLineConfig> lineCodeMap = new HashMap<>();
        for (ReportLineConfig cfg : allConfigs) {
            if (cfg.getLineCode() != null && !cfg.getLineCode().isBlank()) {
                lineCodeMap.put(cfg.getLineCode(), cfg);
            }
        }

        // Generate Kenya posting file (includes both KES and USD rows detected per-key)
        addCountryPostingToZip(zipOut, date, "KE", "KENYA", analyticsData, lineCodeMap);

        // Generate Uganda posting file (includes UGX and USD rows detected per-key)
        addCountryPostingToZip(zipOut, date, "UG", "UGANDA", analyticsData, lineCodeMap);

        // Generate Tanzania posting file
        addCountryPostingToZip(zipOut, date, "TZ", "TANZANIA", analyticsData, lineCodeMap);

        // Generate Rwanda posting file
        addCountryPostingToZip(zipOut, date, "RW", "RWANDA", analyticsData, lineCodeMap);

        // Generate Congo posting file
        addCountryPostingToZip(zipOut, date, "CD", "CONGO", analyticsData, lineCodeMap);

        // Generate South Sudan posting file
        addCountryPostingToZip(zipOut, date, "SS", "SOUTH_SUDAN", analyticsData, lineCodeMap);

        // Only generate per-country posting files (one file per country). No consolidated currency files.

        zipOut.close();

        log.info("Successfully generated Mastercard Posting ZIP");
        return new ByteArrayInputStream(bos.toByteArray());
    }

    /**
     * Add a country-specific posting file to the ZIP.
     */
    private void addCountryPostingToZip(ZipOutputStream zipOut, String date, String countryCode,
            String countryName, Map<String, BigDecimal> data, Map<String, ReportLineConfig> lineCodeMap) throws IOException {

        Workbook workbook = new XSSFWorkbook();
        Sheet uploadSheet = workbook.createSheet("UPLOAD");

        // Currency is detected per-key inside the sheet generator
        generateCountryPostingSheet(uploadSheet, date, countryCode, data, lineCodeMap);

        ByteArrayOutputStream countryBos = new ByteArrayOutputStream();
        workbook.write(countryBos);
        workbook.close();

        String fileName = countryName.toLowerCase() + "_posting_" + date + ".xlsx";
        ZipEntry zipEntry = new ZipEntry(fileName);
        zipOut.putNextEntry(zipEntry);
        zipOut.write(countryBos.toByteArray());
        zipOut.closeEntry();

        log.info("Added {} to ZIP", fileName);
    }

    /**
     * Generate country-specific posting sheet.
     */
    private void generateCountryPostingSheet(Sheet sheet, String date, String countryCode,
            Map<String, BigDecimal> data, Map<String, ReportLineConfig> lineCodeMap) {

        CellStyle headerStyle = createHeaderStyle(sheet.getWorkbook());
        CellStyle numberStyle = createNumberStyle(sheet.getWorkbook());

        int rowNum = 0;

        // Headers
        Row headerRow = sheet.createRow(rowNum++);
        for (int i = 0; i < UPLOAD_HEADERS.length; i++) {
            Cell cell = headerRow.createCell(i);
            cell.setCellValue(UPLOAD_HEADERS[i]);
            cell.setCellStyle(headerStyle);
        }

        String formattedDate = formatDateForPosting(date);
        String valueDate = formatValueDate(date);

        // Get all data keys for this country. Prefer country_code from ReportLineConfig if present
        List<String> countryKeys = data.keySet().stream()
                .filter(key -> {
                    ReportLineConfig cfg = lineCodeMap.get(key);
                    if (cfg != null && cfg.getCountryCode() != null && !cfg.getCountryCode().isBlank()) {
                        return cfg.getCountryCode().equalsIgnoreCase(countryCode);
                    }
                    // Fallback: detect from key prefix or invoice markers
                    return getCountryFromKey(key).equalsIgnoreCase(countryCode);
                })
                .sorted()
                .toList();

        for (String key : countryKeys) {
            BigDecimal value = data.get(key);
            if (value.compareTo(BigDecimal.ZERO) == 0) continue;

            Row row = sheet.createRow(rowNum++);

            // Get config for this key
            ReportLineConfig cfg = lineCodeMap.get(key);

            // GL Account - prefer config if available
            String glAccount = (cfg != null && cfg.getGlNumber() != null && !cfg.getGlNumber().isBlank())
                    ? cfg.getGlNumber()
                    : getGlForKey(key, countryCode);
            row.createCell(0).setCellValue(glAccount);

            // Currency -> detect per key (so Kenya file will include both KES and USD rows)
            String rowCurrency = detectCurrencyForKey(key, countryCode, cfg);
            row.createCell(1).setCellValue(rowCurrency);

            // Amount
            Cell amountCell = row.createCell(2);
            amountCell.setCellValue(value.abs().doubleValue());
            amountCell.setCellStyle(numberStyle);

            // Narration
            String narration = (cfg != null && cfg.getPostingNarrationPattern() != null && !cfg.getPostingNarrationPattern().isBlank())
                    ? cfg.getPostingNarrationPattern().replace("{DATE}", formattedDate)
                    : getPostingNarration(key, formattedDate);
            row.createCell(3).setCellValue(narration);

            // Value Date
            row.createCell(4).setCellValue(valueDate);

            // Entry Type (DR or CR) - use config entry_type or fallback to key pattern
            String entryType = isDebit(cfg, key) ? "DR" : "CR";
            row.createCell(5).setCellValue(entryType);

            // If postingGl configured and not Kenya, emit offset row with opposite entry on postingGl
            if (cfg != null && cfg.getPostingGl() != null && !cfg.getPostingGl().isBlank() && !"KE".equalsIgnoreCase(countryCode)) {
                String postingGl = cfg.getPostingGl();
                boolean postingIsDebit = !isDebit(cfg, key); // opposite of primary

                Row offsetRow = sheet.createRow(rowNum++);
                offsetRow.createCell(0).setCellValue(postingGl);
                offsetRow.createCell(1).setCellValue(rowCurrency);
                Cell offsetAmountCell = offsetRow.createCell(2);
                offsetAmountCell.setCellValue(value.abs().doubleValue());
                offsetAmountCell.setCellStyle(numberStyle);
                offsetRow.createCell(3).setCellValue(narration);
                offsetRow.createCell(4).setCellValue(valueDate);
                offsetRow.createCell(5).setCellValue(postingIsDebit ? "DR" : "CR");
            }
        }

        // Auto-size columns
        for (int i = 0; i < UPLOAD_HEADERS.length; i++) {
            sheet.autoSizeColumn(i);
        }
    }

    /**
     * Detect currency for a given key. Priority: ReportLineConfig.currencyCode -> key pattern -> country default.
     */
    private String detectCurrencyForKey(String key, String countryCode, ReportLineConfig cfg) {
        if (cfg != null && cfg.getCurrencyCode() != null && !cfg.getCurrencyCode().isBlank()) {
            return cfg.getCurrencyCode().toUpperCase();
        }

        String upperKey = key.toUpperCase();
        if (upperKey.contains("USD") || upperKey.startsWith("CD_") || upperKey.startsWith("SS_") || upperKey.contains("INVOICE_USD") || upperKey.contains("INTERNATIONAL")) {
            return "USD";
        }

        // Fall back to country local currency
        return switch (countryCode) {
            case "KE" -> "KES";
            case "UG" -> "UGX";
            case "TZ" -> "TZS";
            case "RW" -> "RWF";
            case "CD" -> "USD";
            case "SS" -> "USD";
            default -> "TBC";
        };
    }

    // ==================== Helper Methods ====================

    /**
     * Determine if entry is DEBIT based on ReportLineConfig.entryType or fallback to key pattern.
     * The entry_type is now configured directly in mc_report_line_config table.
     */
    private boolean isDebit(ReportLineConfig cfg, String key) {
        // First check entryType directly from ReportLineConfig
        if (cfg != null && cfg.getEntryType() != null) {
            return cfg.getEntryType() == ReportLineConfig.EntryType.DEBIT;
        }

        // Fallback: derive from key pattern
        String upperKey = key.toUpperCase();
        return !upperKey.contains("_FEE") &&
               !upperKey.contains("_CR") &&
               !upperKey.contains("CREDIT") &&
               !upperKey.contains("REVERSAL");
    }

    private String formatDateForPosting(String date) {
        LocalDate localDate = LocalDate.parse(date);
        DateTimeFormatter outputFormatter = DateTimeFormatter.ofPattern("ddMMyy");
        DateTimeFormatter dayFormatter = DateTimeFormatter.ofPattern("dd");

        if (localDate.getDayOfWeek() == DayOfWeek.MONDAY) {
            LocalDate saturday = localDate.minusDays(2);
            return saturday.format(dayFormatter) + "-" + localDate.format(outputFormatter);
        }
        return localDate.format(outputFormatter);
    }

    private String formatValueDate(String date) {
        LocalDate localDate = LocalDate.parse(date);
        return localDate.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"));
    }

    private String getCountryFromKey(String key) {
        if (key.startsWith("KE_")) return "KE";
        if (key.startsWith("UG_")) return "UG";
        if (key.startsWith("TZ_")) return "TZ";
        if (key.startsWith("RW_")) return "RW";
        if (key.startsWith("CD_")) return "CD";
        if (key.startsWith("SS_")) return "SS";
        if (key.contains("INVOICE")) return "KE";
        return "KE";
    }

    private String getGlForKey(String key, String countryCode) {
        // Try to get GL from ReportLineConfig by lineCode
        Optional<ReportLineConfig> lineConfig = reportLineConfigRepository.findByLineCode(key);

        if (lineConfig.isPresent() && lineConfig.get().getGlNumber() != null) {
            return lineConfig.get().getGlNumber();
        }

        // Return placeholder based on country
        return switch (countryCode) {
            case "KE" -> "000XXXXXXXXXX";
            case "UG" -> "100XXXXXXXXXX";
            case "TZ" -> "300XXXXXXXXXX";
            case "RW" -> "400XXXXXXXXXX";
            case "CD" -> "150XXXXXXXXXX";
            case "SS" -> "081XXXXXXXXXX";
            default -> "TBC";
        };
    }

    private String getPostingNarration(String key, String date) {
        String type = key.contains("_") ? key.substring(key.indexOf("_") + 1) : key;
        type = type.toUpperCase();
        if (type.contains("ATM")) return "MCATMASAT " + date;
        if (type.contains("POS")) return "MCPOSASAT " + date;
        if (type.contains("ISSUING")) return "MCATMandposASAT " + date;
        if (type.contains("CREDIT")) return "MCCREDITSASAT " + date;
        if (type.contains("REVERSAL")) return "MCREVASAT " + date;
        if (type.contains("CHARGEBACK")) return "mcchargebk " + date;
        if (type.contains("FEE")) return "MCINTASAT " + date;
        if (type.contains("INVOICE")) return "MCCLRNASAT " + date;
        if (type.contains("FEECOL")) return "MCCLRNASAT " + date;
        return "MCSETTASAT " + date;
    }

    // ==================== Style Creation Methods ====================

    private CellStyle createHeaderStyle(Workbook workbook) {
        CellStyle style = workbook.createCellStyle();
        Font font = workbook.createFont();
        font.setBold(true);
        font.setFontHeightInPoints((short) 11);
        style.setFont(font);
        style.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        style.setBorderBottom(BorderStyle.THIN);
        style.setBorderTop(BorderStyle.THIN);
        style.setBorderLeft(BorderStyle.THIN);
        style.setBorderRight(BorderStyle.THIN);
        style.setAlignment(HorizontalAlignment.CENTER);
        return style;
    }

    private CellStyle createNumberStyle(Workbook workbook) {
        CellStyle style = workbook.createCellStyle();
        DataFormat format = workbook.createDataFormat();
        style.setDataFormat(format.getFormat("#,##0.00"));
        style.setAlignment(HorizontalAlignment.RIGHT);
        return style;
    }
}
