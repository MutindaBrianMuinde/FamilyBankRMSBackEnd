package co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.ATM.Utils;

import co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.ATM.Utils.config.*;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.math.RoundingMode;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Settlement Excel Writer - Generates Mastercard Settlement reports.
 * Uses dynamic configuration from database for all queries and report lines.
 */
@Service
@Slf4j
public class SettWritter {

    @Autowired
    private DynamicAnalyticsService analyticsService;

    @Autowired
    private ReportLineConfigRepository reportLineConfigRepository;

    // Sheet Names
    private static final String SUMMARY_SHEET = "Summary";

    /**
     * Generate complete settlement Excel file for a given date.
     */
    public ByteArrayInputStream generateExcelPerDate(String date) throws IOException {
        log.info("Generating Mastercard Settlement Excel for date: {}", date);

        Workbook workbook = new XSSFWorkbook();

        // Execute all queries and cache results
        Map<String, BigDecimal> analyticsData = analyticsService.executeAllQueries(date);
        log.info("Executed {} queries for analytics", analyticsData.size());

        // Create all sheets
        Sheet summarySheet = workbook.createSheet(SUMMARY_SHEET);

        // Generate each sheet
        generateSummarySheet(summarySheet, date, analyticsData);

        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        workbook.write(bos);
        workbook.close();

        log.info("Successfully generated Mastercard Settlement Excel");
        return new ByteArrayInputStream(bos.toByteArray());
    }

    /**
     * Generate Summary sheet with overview of all transactions.
     */
    private void generateSummarySheet(Sheet sheet, String date, Map<String, BigDecimal> data) {
        CellStyle headerStyle = createHeaderStyle(sheet.getWorkbook());
        CellStyle titleStyle = createTitleStyle(sheet.getWorkbook());
        CellStyle numberStyle = createNumberStyle(sheet.getWorkbook());
        CellStyle boldStyle = createBoldStyle(sheet.getWorkbook());

        int rowNum = 0;

        // Build lookup map from lineCode -> ReportLineConfig for GL, narration, and entry type
        List<co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.ATM.Utils.config.ReportLineConfig> allConfigs = reportLineConfigRepository.findByShowInReportTrueAndActiveTrueOrderByDisplayOrder();
        Map<String, co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.ATM.Utils.config.ReportLineConfig> lineCodeMap = new HashMap<>();
        for (co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.ATM.Utils.config.ReportLineConfig cfg : allConfigs) {
            if (cfg.getLineCode() != null && !cfg.getLineCode().isBlank()) {
                lineCodeMap.put(cfg.getLineCode(), cfg);
            }
        }

        // Title
        Row titleRow = sheet.createRow(rowNum++);
        Cell titleCell = titleRow.createCell(0);
        titleCell.setCellValue("MASTERCARD SETTLEMENT SUMMARY - " + formatDateForDisplay(date));
        titleCell.setCellStyle(titleStyle);
        // Merge title across all header columns (now 8 columns: 0..7)
        sheet.addMergedRegion(new CellRangeAddress(0, 0, 0, 7));

        rowNum++; // Empty row

        // Headers
        Row headerRow = sheet.createRow(rowNum++);
        // Add Rate column after GL (index 2). Final columns: Description, Gl, Rate, DR(KES), CR(KES), DR(USD), CR(USD), Narration
        String[] headers = {"Description", "Gl", "Rate", "DR (KES)", "CR (KES)", "DR (USD)", "CR (USD)", "Narration"};
        for (int i = 0; i < headers.length; i++) {
            Cell cell = headerRow.createCell(i);
            cell.setCellValue(headers[i]);
            cell.setCellStyle(headerStyle);
        }

        // Summary by Country - KES then USD
        rowNum = addCountrySummarySection(sheet, rowNum, "KENYA", "KE", data, lineCodeMap, date, numberStyle, boldStyle);
        rowNum = addCountrySummarySection(sheet, rowNum, "UGANDA", "UG", data, lineCodeMap, date, numberStyle, boldStyle);
        rowNum = addCountrySummarySection(sheet, rowNum, "TANZANIA", "TZ", data, lineCodeMap, date, numberStyle, boldStyle);
        rowNum = addCountrySummarySection(sheet, rowNum, "RWANDA", "RW", data, lineCodeMap, date, numberStyle, boldStyle);
        rowNum = addCountrySummarySection(sheet, rowNum, "CONGO", "CD", data, lineCodeMap, date, numberStyle, boldStyle);
        rowNum = addCountrySummarySection(sheet, rowNum, "SOUTH SUDAN", "SS", data, lineCodeMap, date, numberStyle, boldStyle);

        // Totals
        rowNum++;
        Row totalsRow = sheet.createRow(rowNum++);
        totalsRow.createCell(0).setCellValue("GRAND TOTALS");
        totalsRow.getCell(0).setCellStyle(boldStyle);

        BigDecimal totalKesDr = BigDecimal.ZERO;
        BigDecimal totalKesCr = BigDecimal.ZERO;
        BigDecimal totalUsdDr = BigDecimal.ZERO;
        BigDecimal totalUsdCr = BigDecimal.ZERO;

        for (Map.Entry<String, BigDecimal> entry : data.entrySet()) {
            String key = entry.getKey();
            BigDecimal value = entry.getValue();
            ReportLineConfig cfg = lineCodeMap.get(key);
            boolean isDebitEntry = isDebit(cfg, key);
            boolean isKes = shouldIncludeInCurrency(key, "KES", lineCodeMap);
            boolean isUsd = shouldIncludeInCurrency(key, "USD", lineCodeMap);

            if (isKes) {
                if (isDebitEntry) totalKesDr = totalKesDr.add(value);
                else totalKesCr = totalKesCr.add(value);
            }
            if (isUsd) {
                if (isDebitEntry) totalUsdDr = totalUsdDr.add(value);
                else totalUsdCr = totalUsdCr.add(value);
            }
        }

        // Align totals with headers: [0]Desc [1]Gl [2]Rate [3]DR (KES) [4]CR (KES) [5]DR (USD) [6]CR (USD) [7]Narration
        Cell drKesCell = totalsRow.createCell(3);
        drKesCell.setCellValue(totalKesDr.doubleValue());
        drKesCell.setCellStyle(numberStyle);

        Cell crKesCell = totalsRow.createCell(4);
        crKesCell.setCellValue(totalKesCr.doubleValue());
        crKesCell.setCellStyle(numberStyle);

        Cell drUsdCell = totalsRow.createCell(5);
        drUsdCell.setCellValue(totalUsdDr.doubleValue());
        drUsdCell.setCellStyle(numberStyle);

        Cell crUsdCell = totalsRow.createCell(6);
        crUsdCell.setCellValue(totalUsdCr.doubleValue());
        crUsdCell.setCellStyle(numberStyle);

        // Variance
        Row varianceRow = sheet.createRow(rowNum);
        varianceRow.createCell(0).setCellValue("VARIANCE");
        varianceRow.getCell(0).setCellStyle(boldStyle);

        BigDecimal kesVariance = totalKesCr.subtract(totalKesDr);
        BigDecimal usdVariance = totalUsdCr.subtract(totalUsdDr);

        // Place variance under the CR columns (KES -> idx 4, USD -> idx 6)
        Cell kesVarCell = varianceRow.createCell(4);
        kesVarCell.setCellValue(kesVariance.doubleValue());
        kesVarCell.setCellStyle(numberStyle);

        Cell usdVarCell = varianceRow.createCell(6);
        usdVarCell.setCellValue(usdVariance.doubleValue());
        usdVarCell.setCellStyle(numberStyle);

        // Auto-size columns
        for (int i = 0; i < headers.length; i++) {
            sheet.autoSizeColumn(i);
        }
    }

    /**
     * Add a country summary section to the summary sheet.
     * Uses entry_type from config to determine debit/credit placement.
     * Uses countryCode and currencyCode from ReportLineConfig for filtering.
     */
    private int addCountrySummarySection(Sheet sheet, int startRow, String countryName, String countryCode,
            Map<String, BigDecimal> data, Map<String, co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.ATM.Utils.config.ReportLineConfig> lineCodeMap, String date,
             CellStyle numberStyle, CellStyle boldStyle) {

        Row countryHeader = sheet.createRow(startRow++);
        countryHeader.createCell(0).setCellValue(countryName);
        countryHeader.getCell(0).setCellStyle(boldStyle);

        // Filter keys for this country using countryCode from config or key prefix as fallback
        List<String> countryKeys = data.keySet().stream()
                .filter(key -> {
                    ReportLineConfig cfg = lineCodeMap.get(key);
                    if (cfg != null && cfg.getCountryCode() != null && !cfg.getCountryCode().isBlank()) {
                        return cfg.getCountryCode().equalsIgnoreCase(countryCode);
                    }
                    // Fallback: check key prefix
                    return key.startsWith(countryCode + "_");
                })
                .sorted()
                .toList();

        // Separate KES and USD keys based on configuration
        List<String> kesKeys = countryKeys.stream()
                .filter(k -> shouldIncludeInCurrency(k, "KES", lineCodeMap))
                .toList();
        List<String> usdKeys = countryKeys.stream()
                .filter(k -> shouldIncludeInCurrency(k, "USD", lineCodeMap))
                .toList();

        String postingDate = formatDateForPosting(date);
        BigDecimal kesDrTotal = BigDecimal.ZERO;
        BigDecimal kesCrTotal = BigDecimal.ZERO;
        BigDecimal usdDrTotal = BigDecimal.ZERO;
        BigDecimal usdCrTotal = BigDecimal.ZERO;

        // KES Entries
        for (String key : kesKeys) {
            BigDecimal value = data.get(key);
            if (value.compareTo(BigDecimal.ZERO) == 0) continue;

            Row row = sheet.createRow(startRow++);
            ReportLineConfig cfg = lineCodeMap.get(key);

            // Description
            String displayName = (cfg != null && cfg.getDisplayName() != null)
                    ? cfg.getDisplayName()
                    : getDisplayName(key);
            row.createCell(0).setCellValue("  " + displayName);

            // GL Number
            String glNumber = (cfg != null && cfg.getGlNumber() != null && !cfg.getGlNumber().isBlank())
                    ? cfg.getGlNumber()
                    : getGlForKey(key, countryCode);
            row.createCell(1).setCellValue(glNumber);

            // DR/CR based on entry type from config
            boolean isDebitEntry = isDebit(cfg, key);
            if (isDebitEntry) {
                // Shifted right by 1 due to Rate column at index 2
                Cell drCell = row.createCell(3);
                drCell.setCellValue(value.abs().doubleValue());
                drCell.setCellStyle(numberStyle);
                kesDrTotal = kesDrTotal.add(value.abs());
            } else {
                Cell crCell = row.createCell(4);
                crCell.setCellValue(value.abs().doubleValue());
                crCell.setCellStyle(numberStyle);
                kesCrTotal = kesCrTotal.add(value.abs());
            }

            // Narration (shifted to index 7)
            String narration = (cfg != null && cfg.getPostingNarrationPattern() != null && !cfg.getPostingNarrationPattern().isBlank())
                    ? cfg.getPostingNarrationPattern().replace("{DATE}", postingDate)
                    : getPostingNarration(key, postingDate);
            row.createCell(7).setCellValue(narration);
        }

        // Subtotal KES
        Row subtotalKes = sheet.createRow(startRow++);
        subtotalKes.createCell(0).setCellValue("  Subtotal " + countryName);
        subtotalKes.getCell(0).setCellStyle(boldStyle);
        Cell subKesDr = subtotalKes.createCell(3);
        subKesDr.setCellValue(kesDrTotal.doubleValue());
        subKesDr.setCellStyle(numberStyle);
        Cell subKesCr = subtotalKes.createCell(4);
        subKesCr.setCellValue(kesCrTotal.doubleValue());
        subKesCr.setCellStyle(numberStyle);

        startRow++; // Empty row

        // USD Entries
        for (String key : usdKeys) {
            BigDecimal value = data.get(key);
            if (value.compareTo(BigDecimal.ZERO) == 0) continue;

            Row row = sheet.createRow(startRow++);
            ReportLineConfig cfg = lineCodeMap.get(key);

            // Description
            String displayName = (cfg != null && cfg.getDisplayName() != null)
                    ? cfg.getDisplayName()
                    : getDisplayName(key);
            row.createCell(0).setCellValue("  " + displayName);

            // GL Number
            String glNumber = (cfg != null && cfg.getGlNumber() != null && !cfg.getGlNumber().isBlank())
                    ? cfg.getGlNumber()
                    : getGlForKey(key, countryCode);
            row.createCell(1).setCellValue(glNumber);

            // Rate and local amount (for USD rows)
            BigDecimal localAmount = BigDecimal.ZERO;
            if (cfg != null && Boolean.TRUE.equals(cfg.getCalculateRate()) && cfg.getLocalAmountSql() != null && !cfg.getLocalAmountSql().isBlank()) {
                localAmount = analyticsService.getLocalAmountForLine(key);
                // compute rate: local / usd if usd non-zero
                BigDecimal rate;
                if (value.compareTo(BigDecimal.ZERO) != 0) {
                    try {
                        rate = localAmount.divide(value, 6, RoundingMode.HALF_UP);
                    } catch (Exception e) {
                        rate = BigDecimal.ZERO;
                    }
                } else {
                    rate = BigDecimal.ZERO;
                }
                Cell rateCell = row.createCell(2);
                rateCell.setCellValue(rate.doubleValue());
                rateCell.setCellStyle(numberStyle);
            }

            // DR/CR based on entry type from config
            boolean isDebitEntry = isDebit(cfg, key);
            if (isDebitEntry) {
                Cell drUsdCell = row.createCell(5);
                drUsdCell.setCellValue(value.abs().doubleValue());
                drUsdCell.setCellStyle(numberStyle);
                usdDrTotal = usdDrTotal.add(value.abs());

                // place local amount in KES DR column if available
                if (localAmount.compareTo(BigDecimal.ZERO) != 0) {
                    Cell drKesCell = row.createCell(3);
                    drKesCell.setCellValue(localAmount.doubleValue());
                    drKesCell.setCellStyle(numberStyle);
                }
            } else {
                Cell crUsdCell = row.createCell(6);
                crUsdCell.setCellValue(value.abs().doubleValue());
                crUsdCell.setCellStyle(numberStyle);
                usdCrTotal = usdCrTotal.add(value.abs());

                // place local amount in KES CR column if available
                if (localAmount.compareTo(BigDecimal.ZERO) != 0) {
                    Cell crKesCell = row.createCell(4);
                    crKesCell.setCellValue(localAmount.doubleValue());
                    crKesCell.setCellStyle(numberStyle);
                }
            }

            // Narration
            String narration = (cfg != null && cfg.getPostingNarrationPattern() != null && !cfg.getPostingNarrationPattern().isBlank())
                    ? cfg.getPostingNarrationPattern().replace("{DATE}", postingDate)
                    : getPostingNarration(key, postingDate);
            row.createCell(7).setCellValue(narration);
        }

        // Subtotal USD
        Row subtotalUsd = sheet.createRow(startRow++);
        subtotalUsd.createCell(0).setCellValue("  Subtotal " + countryName + " (USD)");
        subtotalUsd.getCell(0).setCellStyle(boldStyle);
        Cell subUsdDr = subtotalUsd.createCell(5);
        subUsdDr.setCellValue(usdDrTotal.doubleValue());
        subUsdDr.setCellStyle(numberStyle);
        Cell subUsdCr = subtotalUsd.createCell(6);
        subUsdCr.setCellValue(usdCrTotal.doubleValue());
        subUsdCr.setCellStyle(numberStyle);

        startRow++; // Empty row after country
        return startRow;
    }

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

    private String formatDateForDisplay(String date) {
        LocalDate localDate = LocalDate.parse(date);
        return localDate.format(DateTimeFormatter.ofPattern("dd-MMM-yyyy"));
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

    /**
     * Determine if a key should be included for a specific currency.
     * First checks the currencyCode from ReportLineConfig, then falls back to key pattern.
     */
    private boolean shouldIncludeInCurrency(String key, String currency, Map<String, ReportLineConfig> lineCodeMap) {
        ReportLineConfig cfg = lineCodeMap.get(key);

        // First, check the configured currencyCode if available
        if (cfg != null && cfg.getCurrencyCode() != null && !cfg.getCurrencyCode().isBlank()) {
            return cfg.getCurrencyCode().equalsIgnoreCase(currency);
        }

        // Fallback: derive from key pattern
        if ("USD".equals(currency)) {
            return key.contains("USD") || key.startsWith("CD_") || key.startsWith("SS_") ||
                   key.contains("INVOICE_USD") || key.contains("INTERNATIONAL");
        }
        return !key.contains("USD") && !key.startsWith("CD_") && !key.startsWith("SS_") && !key.contains("INTERNATIONAL");
    }

    private String getDisplayName(String key) {
        // Convert key like KE_ATM_EXCEPTION to "ATM Exception"
        String name = key.contains("_") ? key.substring(key.indexOf("_") + 1) : key;
        return name.replace("_", " ").toLowerCase();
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

    private CellStyle createTitleStyle(Workbook workbook) {
        CellStyle style = workbook.createCellStyle();
        Font font = workbook.createFont();
        font.setBold(true);
        font.setFontHeightInPoints((short) 14);
        style.setFont(font);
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

    private CellStyle createBoldStyle(Workbook workbook) {
        CellStyle style = workbook.createCellStyle();
        Font font = workbook.createFont();
        font.setBold(true);
        style.setFont(font);
        return style;
    }
}
