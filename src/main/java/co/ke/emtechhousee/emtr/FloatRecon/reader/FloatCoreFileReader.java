package co.ke.emtechhousee.emtr.FloatRecon.reader;

import co.ke.emtechhousee.emtr.FloatRecon.dto.CoreFileRow;
import co.ke.emtechhousee.emtr.FloatRecon.util.BranchNameNormaliser;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.hssf.usermodel.HSSFWorkbook;
import org.springframework.stereotype.Component;

import java.io.*;
import java.math.BigDecimal;
import java.util.*;

/**
 * Reads the treasury trial-balance (SOURCE) file and extracts per-branch
 * float and super-agency balances from two fixed GL codes:
 *
 *   A01040003  – Branch Float Account
 *   A01040007  – Super Agency Float Account
 *
 * Layout assumptions (tb sheet):
 *   Row 0  – ignored (date / metadata)
 *   Row 1  – headers: col-0 = "GL_CODE", col-2 onwards = branch names
 *   Row 2+ – data rows keyed by GL code in col-0
 *
 * The reader collects one CoreFileRow per branch (skipping zero-balance
 * branches) and is ready to hand the list to a downstream service that
 * persists to the database.
 */
@Slf4j
@Component
public class FloatCoreFileReader {

    // ── Fixed GL codes ─────────────────────────────────────────────────────
    private static final String FLOAT_GL_CODE       = "A01040003";
    private static final String SUPER_AGENCY_GL_CODE = "A01040007";

    // ── Special GL codes — read from TOTAL column, fixed branch name ───────
    private static final String HO_MAIN_FLOAT_GL_CODE      = "A01040005";
    private static final String HO_MAIN_FLOAT_NAME         = "H/O Main Float Account";
    private static final String MPESA_CORPORATE_GL_CODE    = "A01040040";
    private static final String MPESA_CORPORATE_NAME       = "MPesa Float For Corporates";

    // ── Sheet / layout constants ────────────────────────────────────────────
    private static final int    SHEET_INDEX       = 0;   // "tb" sheet
    private static final int    HEADER_ROW        = 1;   // branch names row
    private static final int    DATA_START_ROW    = 2;   // first data row
    private static final int    GL_CODE_COL       = 0;
    private static final int    BRANCH_START_COL  = 2;   // first branch column
    // ───────────────────────────────────────────────────────────────────────

    /**
     * Reads one or more Excel files and returns a flat list of CoreFileRows,
     * one per branch (union of branches found in either GL row).
     */
    public List<CoreFileRow> read(List<File> files) {

        List<CoreFileRow> result = new ArrayList<>();

        for (File file : files) {
            log.info("[FloatCoreReader] Processing: {}", file.getAbsolutePath());
            try {
                String ext = extension(file.getName());
                if (ext.equals("xlsx") || ext.equals("xls")) {
                    result.addAll(readExcel(file, ext));
                } else {
                    log.warn("[FloatCoreReader] Unsupported file type '{}' – skipping", file.getName());
                }
            } catch (Exception e) {
                log.error("[FloatCoreReader] Failed to read '{}': {}", file.getName(), e.getMessage(), e);
                throw new RuntimeException("Failed to read core float file: " + file.getName(), e);
            }
        }

        log.info("[FloatCoreReader] Total rows extracted: {}", result.size());
        return result;
    }

    // ── Excel reading ──────────────────────────────────────────────────────

    private List<CoreFileRow> readExcel(File file, String ext) throws IOException {

        try (InputStream is = new FileInputStream(file);
             Workbook wb = ext.equals("xlsx") ? new XSSFWorkbook(is) : new HSSFWorkbook(is)) {

            Sheet sheet = wb.getSheetAt(SHEET_INDEX);
            log.info("[FloatCoreReader] Sheet='{}', lastRow={}", sheet.getSheetName(), sheet.getLastRowNum());

            // Step 1 – build branch-name → column-index map from header row
            //          also capture the TOTAL column index
            Row headerRow = sheet.getRow(HEADER_ROW);
            Map<Integer, String> colToBranch = buildColumnMap(headerRow);
            int totalColIndex = findTotalColumnIndex(headerRow);

            // Step 2 – locate the target GL rows
            Map<Integer, BigDecimal> floatBalances      = new LinkedHashMap<>();
            Map<Integer, BigDecimal> superAgencyBalances = new LinkedHashMap<>();

            BigDecimal hoMainFloatTotal     = null;  // special: A01040005 TOTAL column
            BigDecimal mpesaCorporateTotal  = null;  // special: A01040040 TOTAL column

            for (int r = DATA_START_ROW; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                if (row == null) continue;

                String glCode = cellStr(row.getCell(GL_CODE_COL));
                if (glCode == null || glCode.isBlank()) continue;

                glCode = glCode.trim().toUpperCase();

                if (FLOAT_GL_CODE.equals(glCode)) {
                    extractBalances(row, colToBranch, floatBalances);
                    log.debug("[FloatCoreReader] Found float GL row at row {}", r);
                } else if (SUPER_AGENCY_GL_CODE.equals(glCode)) {
                    extractBalances(row, colToBranch, superAgencyBalances);
                    log.debug("[FloatCoreReader] Found super-agency GL row at row {}", r);
                } else if (HO_MAIN_FLOAT_GL_CODE.equals(glCode)) {
                    hoMainFloatTotal = totalColIndex >= 0 ? cellDecimal(row.getCell(totalColIndex)) : BigDecimal.ZERO;
                    log.debug("[FloatCoreReader] Found H/O Main Float GL row at row {}, TOTAL={}", r, hoMainFloatTotal);
                } else if (MPESA_CORPORATE_GL_CODE.equals(glCode)) {
                    mpesaCorporateTotal = totalColIndex >= 0 ? cellDecimal(row.getCell(totalColIndex)) : BigDecimal.ZERO;
                    log.debug("[FloatCoreReader] Found MPesa Corporate GL row at row {}, TOTAL={}", r, mpesaCorporateTotal);
                }
            }

            // Step 3 – merge into CoreFileRow list (one per branch)
            List<CoreFileRow> rows = buildRows(colToBranch, floatBalances, superAgencyBalances);

            // Step 4 – append special GL rows
            if (hoMainFloatTotal != null && hoMainFloatTotal.compareTo(BigDecimal.ZERO) != 0) {
                rows.add(CoreFileRow.builder()
                        .branchName(HO_MAIN_FLOAT_NAME)
                        .floatGlCode(HO_MAIN_FLOAT_GL_CODE)
                        .floatBalance(hoMainFloatTotal)
                        .superAgencyGlCode(null)
                        .superAgencyBalance(BigDecimal.ZERO)
                        .build());
                log.info("[FloatCoreReader] Special row '{}' floatBalance={}", HO_MAIN_FLOAT_NAME, hoMainFloatTotal);
            }
            if (mpesaCorporateTotal != null && mpesaCorporateTotal.compareTo(BigDecimal.ZERO) != 0) {
                rows.add(CoreFileRow.builder()
                        .branchName(MPESA_CORPORATE_NAME)
                        .floatGlCode(MPESA_CORPORATE_GL_CODE)
                        .floatBalance(mpesaCorporateTotal)
                        .superAgencyGlCode(null)
                        .superAgencyBalance(BigDecimal.ZERO)
                        .build());
                log.info("[FloatCoreReader] Special row '{}' floatBalance={}", MPESA_CORPORATE_NAME, mpesaCorporateTotal);
            }

            return rows;
        }
    }

    /** Populates col → BigDecimal balance for each branch column in the given row. */
    private void extractBalances(Row row,
                                 Map<Integer, String> colToBranch,
                                 Map<Integer, BigDecimal> target) {
        for (Integer col : colToBranch.keySet()) {
            Cell cell = row.getCell(col);
            BigDecimal val = cellDecimal(cell);
            target.put(col, val);
        }
    }

    /** Builds one CoreFileRow per branch column (skipping all-zero rows). */
    private List<CoreFileRow> buildRows(Map<Integer, String> colToBranch,
                                        Map<Integer, BigDecimal> floatMap,
                                        Map<Integer, BigDecimal> superMap) {
        List<CoreFileRow> rows = new ArrayList<>();

        for (Map.Entry<Integer, String> entry : colToBranch.entrySet()) {
            int    col        = entry.getKey();
            String branchName = entry.getValue();

            BigDecimal floatBal  = floatMap.getOrDefault(col, BigDecimal.ZERO);
            BigDecimal superBal  = superMap.getOrDefault(col, BigDecimal.ZERO);

            if (floatBal.compareTo(BigDecimal.ZERO) == 0
                    && superBal.compareTo(BigDecimal.ZERO) == 0) {
                continue; // nothing to store for this branch
            }

            CoreFileRow row = CoreFileRow.builder()
                    .branchName(branchName)
                    .floatGlCode(FLOAT_GL_CODE)
                    .floatBalance(floatBal)
                    .superAgencyGlCode(SUPER_AGENCY_GL_CODE)
                    .superAgencyBalance(superBal)
                    .build();

            log.debug("[FloatCoreReader] Branch='{}' float={} superAgency={}",
                    branchName, floatBal, superBal);
            rows.add(row);
        }

        return rows;
    }

    // ── Header parsing ─────────────────────────────────────────────────────

    private Map<Integer, String> buildColumnMap(Row headerRow) {
        Map<Integer, String> map = new LinkedHashMap<>();
        if (headerRow == null) return map;

        for (int c = BRANCH_START_COL; c <= headerRow.getLastCellNum(); c++) {
            String name = cellStr(headerRow.getCell(c));
            if (name == null || name.isBlank()) continue;
            // Stop at the TOTAL column — do not include it or anything after it
            if (name.trim().equalsIgnoreCase("TOTAL")) {
                log.info("[FloatCoreReader] Reached TOTAL column at index {} — stopping branch scan", c);
                break;
            }
            map.put(c, BranchNameNormaliser.normalise(name));
        }
        log.info("[FloatCoreReader] Found {} branch columns", map.size());
        return map;
    }

    /** Returns the column index of the "TOTAL" header cell, or -1 if not found. */
    private int findTotalColumnIndex(Row headerRow) {
        if (headerRow == null) return -1;
        for (int c = BRANCH_START_COL; c <= headerRow.getLastCellNum(); c++) {
            String name = cellStr(headerRow.getCell(c));
            if (name != null && name.trim().equalsIgnoreCase("TOTAL")) {
                log.info("[FloatCoreReader] TOTAL column index={}", c);
                return c;
            }
        }
        log.warn("[FloatCoreReader] TOTAL column not found in header row");
        return -1;
    }

    // ── Cell helpers ───────────────────────────────────────────────────────

    private String cellStr(Cell cell) {
        if (cell == null) return null;
        return switch (cell.getCellType()) {
            case STRING  -> cell.getStringCellValue().trim();
            case NUMERIC -> String.valueOf((long) cell.getNumericCellValue());
            case BOOLEAN -> String.valueOf(cell.getBooleanCellValue());
            case FORMULA -> cell.getCachedFormulaResultType() == CellType.NUMERIC
                    ? String.valueOf((long) cell.getNumericCellValue())
                    : cell.getStringCellValue().trim();
            default -> null;
        };
    }

    private BigDecimal cellDecimal(Cell cell) {
        if (cell == null) return BigDecimal.ZERO;
        try {
            return switch (cell.getCellType()) {
                case NUMERIC -> BigDecimal.valueOf(cell.getNumericCellValue());
                case STRING  -> parseDecimal(cell.getStringCellValue());
                case FORMULA -> BigDecimal.valueOf(cell.getNumericCellValue());
                default      -> BigDecimal.ZERO;
            };
        } catch (Exception e) {
            return BigDecimal.ZERO;
        }
    }

    private BigDecimal parseDecimal(String s) {
        if (s == null || s.isBlank()) return BigDecimal.ZERO;
        try { return new BigDecimal(s.replace(",", "").trim()); }
        catch (NumberFormatException e) { return BigDecimal.ZERO; }
    }

    private String extension(String name) {
        int dot = name.lastIndexOf('.');
        return dot >= 0 ? name.substring(dot + 1).toLowerCase() : "";
    }
}