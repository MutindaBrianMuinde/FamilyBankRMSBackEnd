package co.ke.emtechhousee.emtr.CardsSettlement.MastercardSettlement.ATM.Utils.config;

import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.text.NumberFormat;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Dynamic Excel Writer - Generates Excel files based on configuration from database.
 * No hardcoded report rows - everything comes from mc_report_line_config table.
 */
@Service
@Slf4j
public class DynamicExcelWriter {

    @Autowired
    private DynamicReportService reportService;

    @Autowired
    private CountryRepository countryRepository;

    @Autowired
    private ReportLineConfigRepository reportLineConfigRepository;

    private static final String[] POSTING_HEADERS = {
            "Description", "GL Account", "Currency", "Rate", "DR", "CR", "USD DR", "USD CR", "Narration"
    };

    public ByteArrayInputStream generatePostingFile(String date) throws IOException {
        log.info("Generating posting file for date: {}", date);

        // Check if configurations exist (queries are now in report_line_config)
        long reportLineCount = reportLineConfigRepository.count();
        log.info("Found {} report line configurations (with embedded queries)", reportLineCount);

        if (reportLineCount == 0) {
            log.warn("No report line configurations found! Please run V4__Final_Consolidated_Three_Tables.sql to populate configurations.");
        }

        Workbook workbook = new XSSFWorkbook();

        Sheet kesSheet = workbook.createSheet("KES Posting");
        Sheet usdSheet = workbook.createSheet("USD Posting");

        List<ReportLine> allLines = reportService.generateReport(date);
        log.info("Generated {} report lines for date: {}", allLines.size(), date);

        if (allLines.isEmpty()) {
            // Add a message row indicating no data
            Row messageRow = kesSheet.createRow(0);
            messageRow.createCell(0).setCellValue("No transactions found for date " + date);
            messageRow.createCell(1).setCellValue("Please ensure:");
            Row messageRow2 = kesSheet.createRow(1);
            messageRow2.createCell(0).setCellValue("1. Configuration tables are populated (run mc_settlement_config.sql)");
            Row messageRow3 = kesSheet.createRow(2);
            messageRow3.createCell(0).setCellValue("2. Transaction data exists in mastersetreport table for this date");
            Row messageRow4 = kesSheet.createRow(3);
            messageRow4.createCell(0).setCellValue("3. Query configurations match your database table/column names");
        } else {
            List<ReportLine> kesLines = allLines.stream()
                    .filter(line -> !"USD".equals(line.getCurrencyCode()))
                    .toList();
            log.info("KES lines: {}", kesLines.size());
            populatePostingSheet(kesSheet, kesLines, "KES", date);

            List<ReportLine> usdLines = allLines.stream()
                    .filter(line -> "USD".equals(line.getCurrencyCode()))
                    .toList();
            log.info("USD lines: {}", usdLines.size());
            populatePostingSheet(usdSheet, usdLines, "USD", date);
        }

        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        workbook.write(bos);
        workbook.close();

        return new ByteArrayInputStream(bos.toByteArray());
    }

    public ByteArrayInputStream generateCountryPostingZip(String date) throws IOException {
        log.info("Generating country posting zip for date: {}", date);

        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        ZipOutputStream zipOut = new ZipOutputStream(bos);

        List<Country> countries = countryRepository.findByActiveTrueOrderByName();
        log.info("Found {} active countries", countries.size());

        if (countries.isEmpty()) {
            log.warn("No countries configured! Please run the mc_settlement_config.sql script.");
            // Create a default file with message
            Workbook workbook = new XSSFWorkbook();
            Sheet sheet = workbook.createSheet("Configuration Missing");
            Row row = sheet.createRow(0);
            row.createCell(0).setCellValue("No countries configured. Please run mc_settlement_config.sql");

            ByteArrayOutputStream defaultBos = new ByteArrayOutputStream();
            workbook.write(defaultBos);
            workbook.close();

            ZipEntry zipEntry = new ZipEntry("configuration_missing.xlsx");
            zipOut.putNextEntry(zipEntry);
            zipOut.write(defaultBos.toByteArray());
            zipOut.closeEntry();
        }

        for (Country country : countries) {
            Workbook workbook = new XSSFWorkbook();
            Sheet uploadSheet = workbook.createSheet("UPLOAD");

            List<ReportLine> countryLines = reportService.generateReportByCountry(country.getCode(), date);
            log.info("Country {} has {} report lines", country.getName(), countryLines.size());

            if (!countryLines.isEmpty()) {
                populatePostingSheet(uploadSheet, countryLines, country.getCurrencyCode(), date);
            } else {
                Row row = uploadSheet.createRow(0);
                row.createCell(0).setCellValue("No transactions for " + country.getName() + " on " + date);
            }

            ByteArrayOutputStream countryBos = new ByteArrayOutputStream();
            workbook.write(countryBos);
            workbook.close();

            String fileName = country.getCode().toLowerCase() + "_" + date + "_posting.xlsx";
            ZipEntry zipEntry = new ZipEntry(fileName);
            zipOut.putNextEntry(zipEntry);
            zipOut.write(countryBos.toByteArray());
            zipOut.closeEntry();
        }

        zipOut.close();
        return new ByteArrayInputStream(bos.toByteArray());
    }

    private void populatePostingSheet(Sheet sheet, List<ReportLine> lines, String currencyCode, String date) {
        CellStyle headerStyle = createHeaderStyle(sheet.getWorkbook());
        Row headerRow = sheet.createRow(0);
        for (int i = 0; i < POSTING_HEADERS.length; i++) {
            Cell cell = headerRow.createCell(i);
            cell.setCellValue(POSTING_HEADERS[i]);
            cell.setCellStyle(headerStyle);
        }

        CellStyle numberStyle = createNumberStyle(sheet.getWorkbook());
        CellStyle textStyle = sheet.getWorkbook().createCellStyle();

        int rowNum = 1;
        BigDecimal totalDr = BigDecimal.ZERO;
        BigDecimal totalCr = BigDecimal.ZERO;
        BigDecimal totalUsdDr = BigDecimal.ZERO;
        BigDecimal totalUsdCr = BigDecimal.ZERO;

        for (ReportLine line : lines) {
            if (Boolean.TRUE.equals(line.getIsSeparator())) {
                sheet.createRow(rowNum++);
                continue;
            }

            Row row = sheet.createRow(rowNum++);

            row.createCell(0).setCellValue(line.getDisplayName() != null ? line.getDisplayName() : "");
            row.createCell(1).setCellValue(line.getGlNumber() != null ? line.getGlNumber() : "");
            row.createCell(2).setCellValue(line.getCurrencyCode() != null ? line.getCurrencyCode() : currencyCode);

            if (line.getRate() != null) {
                Cell rateCell = row.createCell(3);
                rateCell.setCellValue(line.getRate().doubleValue());
                rateCell.setCellStyle(numberStyle);
            }

            if (line.getDebitAmount() != null && line.getDebitAmount().compareTo(BigDecimal.ZERO) != 0) {
                Cell drCell = row.createCell(4);
                drCell.setCellValue(line.getDebitAmount().doubleValue());
                drCell.setCellStyle(numberStyle);
                totalDr = totalDr.add(line.getDebitAmount());
            }

            if (line.getCreditAmount() != null && line.getCreditAmount().compareTo(BigDecimal.ZERO) != 0) {
                Cell crCell = row.createCell(5);
                crCell.setCellValue(line.getCreditAmount().doubleValue());
                crCell.setCellStyle(numberStyle);
                totalCr = totalCr.add(line.getCreditAmount());
            }

            if (line.getUsdDebitAmount() != null && line.getUsdDebitAmount().compareTo(BigDecimal.ZERO) != 0) {
                Cell usdDrCell = row.createCell(6);
                usdDrCell.setCellValue(line.getUsdDebitAmount().doubleValue());
                usdDrCell.setCellStyle(numberStyle);
                totalUsdDr = totalUsdDr.add(line.getUsdDebitAmount());
            }

            if (line.getUsdCreditAmount() != null && line.getUsdCreditAmount().compareTo(BigDecimal.ZERO) != 0) {
                Cell usdCrCell = row.createCell(7);
                usdCrCell.setCellValue(line.getUsdCreditAmount().doubleValue());
                usdCrCell.setCellStyle(numberStyle);
                totalUsdCr = totalUsdCr.add(line.getUsdCreditAmount());
            }

            row.createCell(8).setCellValue(line.getPostingNarration() != null ? line.getPostingNarration() : "");
        }

        // Add totals row
        rowNum++;
        Row totalRow = sheet.createRow(rowNum++);
        totalRow.createCell(0).setCellValue("TOTALS");
        Cell totalDrCell = totalRow.createCell(4);
        totalDrCell.setCellValue(totalDr.doubleValue());
        totalDrCell.setCellStyle(numberStyle);
        Cell totalCrCell = totalRow.createCell(5);
        totalCrCell.setCellValue(totalCr.doubleValue());
        totalCrCell.setCellStyle(numberStyle);
        Cell totalUsdDrCell = totalRow.createCell(6);
        totalUsdDrCell.setCellValue(totalUsdDr.doubleValue());
        totalUsdDrCell.setCellStyle(numberStyle);
        Cell totalUsdCrCell = totalRow.createCell(7);
        totalUsdCrCell.setCellValue(totalUsdCr.doubleValue());
        totalUsdCrCell.setCellStyle(numberStyle);

        // Add variance row
        Row varianceRow = sheet.createRow(rowNum);
        varianceRow.createCell(0).setCellValue("VARIANCE");
        BigDecimal variance = totalCr.subtract(totalDr);
        BigDecimal usdVariance = totalUsdCr.subtract(totalUsdDr);
        Cell varianceCell = varianceRow.createCell(5);
        varianceCell.setCellValue(variance.doubleValue());
        varianceCell.setCellStyle(numberStyle);
        Cell usdVarianceCell = varianceRow.createCell(7);
        usdVarianceCell.setCellValue(usdVariance.doubleValue());
        usdVarianceCell.setCellStyle(numberStyle);

        // Auto-size columns
        for (int i = 0; i < POSTING_HEADERS.length; i++) {
            sheet.autoSizeColumn(i);
        }
    }

    private CellStyle createHeaderStyle(Workbook workbook) {
        CellStyle style = workbook.createCellStyle();
        Font font = workbook.createFont();
        font.setBold(true);
        font.setFontHeightInPoints((short) 12);
        style.setFont(font);
        style.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        style.setBorderBottom(BorderStyle.THIN);
        style.setBorderTop(BorderStyle.THIN);
        style.setBorderLeft(BorderStyle.THIN);
        style.setBorderRight(BorderStyle.THIN);
        return style;
    }

    private CellStyle createNumberStyle(Workbook workbook) {
        CellStyle style = workbook.createCellStyle();
        DataFormat format = workbook.createDataFormat();
        style.setDataFormat(format.getFormat("#,##0.00"));
        style.setAlignment(HorizontalAlignment.RIGHT);
        return style;
    }

    private String formatMoney(BigDecimal amount) {
        if (amount == null) return "";
        NumberFormat formatter = NumberFormat.getNumberInstance(Locale.US);
        formatter.setMinimumFractionDigits(2);
        formatter.setMaximumFractionDigits(2);
        return formatter.format(amount);
    }
}
