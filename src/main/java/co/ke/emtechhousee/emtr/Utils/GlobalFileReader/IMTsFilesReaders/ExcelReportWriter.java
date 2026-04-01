package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.IMTsFilesReaders;

import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.util.Date;
import java.util.List;

/**
 * Generic Excel report writer.
 *
 * <p>Column headers are derived automatically from the DTO field names (camelCase → Title Case).
 * All field types are handled:
 * <ul>
 *   <li>{@link Date}       – native Excel date cell, formatted {@code dd/MM/yyyy}</li>
 *   <li>{@link BigDecimal} – numeric cell, formatted {@code #,##0.00}</li>
 *   <li>{@link Number}     – numeric cell (plain)</li>
 *   <li>everything else    – string cell via {@code toString()}</li>
 * </ul>
 *
 * <p>Usage:
 * <pre>{@code
 *   excelReportWriter.write(records, "/path/to/output.xlsx");
 * }</pre>
 */
@Slf4j
@Component
public class ExcelReportWriter {

    /**
     * Writes {@code records} to an XLSX file at {@code outputPath}.
     *
     * @param records    the list of DTO objects to export; must not be {@code null}
     * @param outputPath absolute path of the XLSX file to create (parent dirs are auto-created)
     * @return the written {@link File}
     * @throws RuntimeException if the file cannot be written
     */
    public <T> File write(List<T> records, String outputPath) {
        if (records == null) {
            throw new IllegalArgumentException("records must not be null");
        }

        // Obtain declared fields from the first element's class (or empty if list is empty)
        Field[] fields = records.isEmpty()
                ? new Field[0]
                : records.get(0).getClass().getDeclaredFields();

        for (Field f : fields) {
            f.setAccessible(true);
        }

        try (XSSFWorkbook workbook = new XSSFWorkbook()) {

            Sheet sheet = workbook.createSheet("Records");

            // ── Styles ────────────────────────────────────────────────────────
            CellStyle headerStyle = workbook.createCellStyle();
            Font headerFont = workbook.createFont();
            headerFont.setBold(true);
            headerStyle.setFont(headerFont);

            DataFormat dataFormat = workbook.createDataFormat();

            CellStyle amountStyle = workbook.createCellStyle();
            amountStyle.setDataFormat(dataFormat.getFormat("#,##0.00"));

            CellStyle dateStyle = workbook.createCellStyle();
            dateStyle.setDataFormat(dataFormat.getFormat("dd/MM/yyyy"));

            // ── Header row ────────────────────────────────────────────────────
            Row headerRow = sheet.createRow(0);
            for (int i = 0; i < fields.length; i++) {
                Cell cell = headerRow.createCell(i);
                cell.setCellValue(toTitle(fields[i].getName()));
                cell.setCellStyle(headerStyle);
            }

            // ── Data rows ─────────────────────────────────────────────────────
            int rowIdx = 1;
            for (T record : records) {
                Row row = sheet.createRow(rowIdx++);
                for (int i = 0; i < fields.length; i++) {
                    Cell cell = row.createCell(i);
                    Object value;
                    try {
                        value = fields[i].get(record);
                    } catch (IllegalAccessException e) {
                        value = null;
                    }

                    if (value == null) {
                        cell.setCellValue("");
                    } else if (value instanceof Date date) {
                        cell.setCellValue(date);
                        cell.setCellStyle(dateStyle);
                    } else if (value instanceof BigDecimal bd) {
                        cell.setCellValue(bd.doubleValue());
                        cell.setCellStyle(amountStyle);
                    } else if (value instanceof Number num) {
                        cell.setCellValue(num.doubleValue());
                    } else {
                        cell.setCellValue(value.toString());
                    }
                }
            }

            // ── Auto-size all columns ─────────────────────────────────────────
            for (int i = 0; i < fields.length; i++) {
                sheet.autoSizeColumn(i);
            }

            // ── Write to disk ─────────────────────────────────────────────────
            File outFile = new File(outputPath);
            if (outFile.getParentFile() != null) {
                outFile.getParentFile().mkdirs();
            }
            try (FileOutputStream fos = new FileOutputStream(outFile)) {
                workbook.write(fos);
            }

            log.info("Excel report written → '{}' ({} record(s))", outFile.getAbsolutePath(), records.size());
            return outFile;

        } catch (IOException e) {
            throw new RuntimeException("Failed to write Excel report to '" + outputPath + "': " + e.getMessage(), e);
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Helpers
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Converts a camelCase field name to a human-readable title.
     * Examples:
     * <ul>
     *   <li>{@code tranDate}          → {@code Tran Date}</li>
     *   <li>{@code baseAmount}        → {@code Base Amount}</li>
     *   <li>{@code shareOfFX}         → {@code Share Of FX}</li>
     *   <li>{@code totalCommission}   → {@code Total Commission}</li>
     * </ul>
     */
    static String toTitle(String camelCase) {
        if (camelCase == null || camelCase.isEmpty()) return camelCase;
        // Insert a space before every uppercase letter that follows a lowercase letter or digit
        String spaced = camelCase.replaceAll("(?<=[a-z0-9])([A-Z])", " $1");
        return Character.toUpperCase(spaced.charAt(0)) + spaced.substring(1);
    }
}
