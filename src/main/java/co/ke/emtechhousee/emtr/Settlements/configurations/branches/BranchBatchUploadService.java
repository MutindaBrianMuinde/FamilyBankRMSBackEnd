package co.ke.emtechhousee.emtr.Settlements.configurations.branches;

import co.ke.emtechhousee.emtr.Settlements.configurations.branches.dto.BranchRequest;
import co.ke.emtechhousee.emtr.Settlements.configurations.branches.dto.BranchUploadResult;
import co.ke.emtechhousee.emtr.Settlements.configurations.branches.enums.BranchType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.*;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Handles generation of the branch batch-upload Excel template and
 * processing of uploaded branch data files.
 *
 * Template columns (sheet "BRANCHES"):
 *  0  Name*               1  Branch Code*          2  Legacy Code
 *  3  Settlement Account* 4  Commission Account     5  FX Gain Account
 *  6  Shared Account      7  Currency*              8  Subsidiary ID*
 *  9  Module Type ID*     10 Branch Type*           11 Is Special Rate*
 * 12  Special Rate Code
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BranchBatchUploadService {

    private static final String SHEET_DATA         = "BRANCHES";
    private static final String SHEET_INSTRUCTIONS = "INSTRUCTIONS";

    // Required column indices
    private static final int COL_NAME              = 0;
    private static final int COL_BRANCH_CODE       = 1;
    private static final int COL_LEGACY_CODE       = 2;
    private static final int COL_SETTLEMENT_ACC    = 3;
    private static final int COL_COMMISSION_ACC    = 4;
    private static final int COL_FXGAIN_ACC        = 5;
    private static final int COL_SHARED_ACC        = 6;
    private static final int COL_CURRENCY          = 7;
    private static final int COL_SUBSIDIARY_ID     = 8;
    private static final int COL_MODULE_TYPE_ID    = 9;
    private static final int COL_BRANCH_TYPE       = 10;
    private static final int COL_IS_SPECIAL_RATE   = 11;
    private static final int COL_SPECIAL_RATE_CODE = 12;

    private static final String[] HEADERS = {
            "Name *",
            "Branch Code *",
            "Legacy Code",
            "Settlement Account *",
            "Commission Account",
            "FX Gain Account",
            "Shared Account",
            "Currency *",
            "Subsidiary ID *",
            "Module Type ID *",
            "Branch Type *",
            "Is Special Rate *",
            "Special Rate Code"
    };

    // Max data rows to apply validation to
    private static final int MAX_DATA_ROWS = 1000;

    private final BranchService branchService;

    // -------------------------------------------------------------------------
    // TEMPLATE GENERATION
    // -------------------------------------------------------------------------

    /**
     * Generates the Excel template as a byte array ready to stream to the client.
     */
    public byte[] generateTemplate() throws IOException {
        try (XSSFWorkbook wb = new XSSFWorkbook();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {

            createDataSheet(wb);
            createInstructionsSheet(wb);

            // Set active sheet to data entry
            wb.setActiveSheet(wb.getSheetIndex(SHEET_DATA));

            wb.write(out);
            return out.toByteArray();
        }
    }

    /** Main data-entry sheet with styled headers and dropdown validations. */
    private XSSFSheet createDataSheet(XSSFWorkbook wb) {
        XSSFSheet sheet = wb.createSheet(SHEET_DATA);

        // ---- Styles --------------------------------------------------------
        CellStyle headerStyle = wb.createCellStyle();
        XSSFFont headerFont = wb.createFont();
        headerFont.setBold(true);
        headerFont.setColor(IndexedColors.WHITE.getIndex());
        headerStyle.setFont(headerFont);
        headerStyle.setFillForegroundColor(new XSSFColor(new byte[]{(byte) 31, (byte) 73, (byte) 125}, null));
        headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        headerStyle.setBorderBottom(BorderStyle.THIN);
        headerStyle.setAlignment(HorizontalAlignment.CENTER);

        CellStyle optionalHeaderStyle = wb.createCellStyle();
        XSSFFont optHeaderFont = wb.createFont();
        optHeaderFont.setBold(true);
        optHeaderFont.setColor(IndexedColors.WHITE.getIndex());
        optionalHeaderStyle.setFont(optHeaderFont);
        optionalHeaderStyle.setFillForegroundColor(new XSSFColor(new byte[]{(byte) 68, (byte) 114, (byte) 196}, null));
        optionalHeaderStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        optionalHeaderStyle.setBorderBottom(BorderStyle.THIN);
        optionalHeaderStyle.setAlignment(HorizontalAlignment.CENTER);

        // ---- Header row (row 0) --------------------------------------------
        Row headerRow = sheet.createRow(0);
        headerRow.setHeightInPoints(20);

        // Required columns (darker): 0,1,3,7,8,9,10,11
        boolean[] required = {
                true, true, false, true, false, false, false, true, true, true, true, true, false
        };

        for (int i = 0; i < HEADERS.length; i++) {
            Cell cell = headerRow.createCell(i);
            cell.setCellValue(HEADERS[i]);
            cell.setCellStyle(required[i] ? headerStyle : optionalHeaderStyle);
        }

        // ---- Column widths -------------------------------------------------
        int[] widths = { 35, 20, 20, 30, 30, 30, 25, 12, 18, 18, 18, 18, 25 };
        for (int i = 0; i < widths.length; i++) {
            sheet.setColumnWidth(i, widths[i] * 256);
        }

        // ---- Freeze header row ---------------------------------------------
        sheet.createFreezePane(0, 1);

        return sheet;
    }

    /** Human-readable instructions sheet. */
    private void createInstructionsSheet(XSSFWorkbook wb) {
        XSSFSheet sheet = wb.createSheet(SHEET_INSTRUCTIONS);
        sheet.setColumnWidth(0, 12 * 256);
        sheet.setColumnWidth(1, 60 * 256);

        CellStyle titleStyle = wb.createCellStyle();
        XSSFFont titleFont = wb.createFont();
        titleFont.setBold(true);
        titleFont.setFontHeightInPoints((short) 13);
        titleStyle.setFont(titleFont);

        CellStyle boldStyle = wb.createCellStyle();
        XSSFFont boldFont = wb.createFont();
        boldFont.setBold(true);
        boldStyle.setFont(boldFont);

        int r = 0;
        addInstRow(sheet, r++, wb, titleStyle, "BRANCH BATCH UPLOAD — INSTRUCTIONS", "");
        addInstRow(sheet, r++, wb, null, "", "");
        addInstRow(sheet, r++, wb, boldStyle, "Sheet:", "Enter all branch data in the 'BRANCHES' sheet.");
        addInstRow(sheet, r++, wb, boldStyle, "Required (*)", "Columns marked with * must not be left blank.");
        addInstRow(sheet, r++, wb, boldStyle, "Capitalisation", "All text values are automatically uppercased during upload. You may enter values in any case.");
        addInstRow(sheet, r++, wb, null, "", "");
        addInstRow(sheet, r++, wb, boldStyle, "Column", "Notes");
        addInstRow(sheet, r++, wb, null, "Name *",               "Branch full name (max 150 chars)");
        addInstRow(sheet, r++, wb, null, "Branch Code *",        "Unique branch code (max 50 chars)");
        addInstRow(sheet, r++, wb, null, "Legacy Code",          "Optional legacy/old system code (max 50 chars)");
        addInstRow(sheet, r++, wb, null, "Settlement Account *", "GL settlement account (max 100 chars)");
        addInstRow(sheet, r++, wb, null, "Commission Account",   "GL commission account (max 100 chars)");
        addInstRow(sheet, r++, wb, null, "FX Gain Account",      "GL FX gain account (max 100 chars)");
        addInstRow(sheet, r++, wb, null, "Shared Account",       "GL shared account (max 100 chars)");
        addInstRow(sheet, r++, wb, null, "Currency *",           "ISO currency code — e.g. KES, USD (automatically uppercased)");
        addInstRow(sheet, r++, wb, null, "Subsidiary ID *",      "Numeric ID of the subsidiary");
        addInstRow(sheet, r++, wb, null, "Module Type ID *",     "Numeric ID of the module type");
        addInstRow(sheet, r++, wb, null, "Branch Type *",        "Accepted values: BRANCH  |  AGENT  (case-insensitive)");
        addInstRow(sheet, r++, wb, null, "Is Special Rate *",    "Accepted values: Y  |  N  (case-insensitive)");
        addInstRow(sheet, r++, wb, null, "Special Rate Code",    "Required only when 'Is Special Rate' is Y (max 50 chars)");
    }

    private void addInstRow(XSSFSheet sheet, int rowIdx, XSSFWorkbook wb, CellStyle style,
                             String col0, String col1) {
        Row row = sheet.createRow(rowIdx);
        Cell c0 = row.createCell(0);
        Cell c1 = row.createCell(1);
        c0.setCellValue(col0);
        c1.setCellValue(col1);
        if (style != null) {
            c0.setCellStyle(style);
        }
    }

    // -------------------------------------------------------------------------
    // BATCH UPLOAD
    // -------------------------------------------------------------------------

    /**
     * Reads the uploaded Excel file and attempts to create each branch row.
     * Each row is processed independently — a failure on one row does not
     * affect the others.
     */
    public BranchUploadResult processBatchUpload(MultipartFile file) throws IOException {
        List<BranchUploadResult.RowResult> rowResults = new ArrayList<>();
        int successCount = 0;
        int failureCount = 0;

        try (InputStream is = file.getInputStream();
             XSSFWorkbook wb = new XSSFWorkbook(is)) {

            XSSFSheet sheet = wb.getSheet(SHEET_DATA);
            if (sheet == null) {
                throw new IllegalArgumentException(
                        "Sheet '" + SHEET_DATA + "' not found. Please use the official template.");
            }

            int lastRow = sheet.getLastRowNum();
            if (lastRow < 1) {
                throw new IllegalArgumentException("The uploaded file contains no data rows.");
            }

            for (int i = 1; i <= lastRow; i++) {
                Row row = sheet.getRow(i);
                if (isRowEmpty(row)) continue;

                String identifier = cellStr(row, COL_NAME);
                if (identifier == null || identifier.isBlank()) {
                    identifier = cellStr(row, COL_BRANCH_CODE);
                }

                try {
                    BranchRequest req = mapRow(row, i + 1);
                    branchService.create(req);
                    rowResults.add(BranchUploadResult.RowResult.builder()
                            .rowNumber(i + 1)
                            .identifier(identifier)
                            .status("SUCCESS")
                            .build());
                    successCount++;
                } catch (Exception e) {
                    log.warn("Batch upload — row {} failed: {}", i + 1, e.getMessage());
                    rowResults.add(BranchUploadResult.RowResult.builder()
                            .rowNumber(i + 1)
                            .identifier(identifier)
                            .status("FAILED")
                            .error(e.getMessage())
                            .build());
                    failureCount++;
                }
            }
        }

        return BranchUploadResult.builder()
                .totalRows(rowResults.size())
                .successCount(successCount)
                .failureCount(failureCount)
                .rows(rowResults)
                .build();
    }

    /** Map a single Excel row to a BranchRequest, throwing with a clear message on any parse error. */
    private BranchRequest mapRow(Row row, int displayRowNum) {
        String name             = requireStr(row, COL_NAME, "Name", displayRowNum);
        String branchCode       = requireStr(row, COL_BRANCH_CODE, "Branch Code", displayRowNum);
        String legacyCode       = cellStr(row, COL_LEGACY_CODE);
        String settlementAcc    = requireStr(row, COL_SETTLEMENT_ACC, "Settlement Account", displayRowNum);
        String commissionAcc    = cellStr(row, COL_COMMISSION_ACC);
        String fxgainAcc        = cellStr(row, COL_FXGAIN_ACC);
        String sharedAcc        = cellStr(row, COL_SHARED_ACC);
        String currency         = requireStr(row, COL_CURRENCY, "Currency", displayRowNum).toUpperCase();
        Long subsidiaryId       = requireLong(row, COL_SUBSIDIARY_ID, "Subsidiary ID", displayRowNum);
        Long moduleTypeId       = requireLong(row, COL_MODULE_TYPE_ID, "Module Type ID", displayRowNum);
        String branchTypeRaw    = requireStr(row, COL_BRANCH_TYPE, "Branch Type", displayRowNum);
        String isSpecialRate    = requireStr(row, COL_IS_SPECIAL_RATE, "Is Special Rate", displayRowNum);
        String specialRateCode  = cellStr(row, COL_SPECIAL_RATE_CODE);

        BranchType branchType;
        try {
            branchType = BranchType.valueOf(branchTypeRaw.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(
                    "Row " + displayRowNum + ": Invalid Branch Type '" + branchTypeRaw +
                    "'. Must be BRANCH or AGENT.");
        }

        String srFlag = isSpecialRate.trim().toUpperCase();
        if (!srFlag.equals("Y") && !srFlag.equals("N")) {
            throw new IllegalArgumentException(
                    "Row " + displayRowNum + ": Is Special Rate must be Y or N, got '" + isSpecialRate + "'.");
        }

        BranchRequest req = new BranchRequest();
        req.setName(name);
        req.setBranchCode(branchCode);
        req.setLegacyCode(blankToNull(legacyCode));
        req.setSettlementAccount(settlementAcc);
        req.setCommissionAccount(blankToNull(commissionAcc));
        req.setFxgainAccount(blankToNull(fxgainAcc));
        req.setSharedAccount(blankToNull(sharedAcc));
        req.setCurrency(currency);
        req.setSubsidiaryId(subsidiaryId);
        req.setModuleTypeId(moduleTypeId);
        req.setType(branchType);
        req.setIsSpecialRate(srFlag);
        req.setSpecialRateCode(blankToNull(specialRateCode));
        return req;
    }

    // -------------------------------------------------------------------------
    // Cell helpers
    // -------------------------------------------------------------------------

    private String cellStr(Row row, int col) {
        if (row == null) return null;
        Cell cell = row.getCell(col, Row.MissingCellPolicy.RETURN_BLANK_AS_NULL);
        if (cell == null) return null;
        return switch (cell.getCellType()) {
            case STRING  -> cell.getStringCellValue().trim();
            case NUMERIC -> {
                // Handle IDs that may have been entered as numbers
                long lv = (long) cell.getNumericCellValue();
                yield String.valueOf(lv);
            }
            case BOOLEAN -> String.valueOf(cell.getBooleanCellValue()).toUpperCase();
            case FORMULA -> cell.getCachedFormulaResultType() == CellType.NUMERIC
                    ? String.valueOf((long) cell.getNumericCellValue())
                    : cell.getRichStringCellValue().getString().trim();
            default -> null;
        };
    }

    private String requireStr(Row row, int col, String fieldName, int rowNum) {
        String val = cellStr(row, col);
        if (val == null || val.isBlank()) {
            throw new IllegalArgumentException("Row " + rowNum + ": '" + fieldName + "' is required.");
        }
        return val;
    }

    private Long requireLong(Row row, int col, String fieldName, int rowNum) {
        Cell cell = row == null ? null : row.getCell(col, Row.MissingCellPolicy.RETURN_BLANK_AS_NULL);
        if (cell == null) {
            throw new IllegalArgumentException("Row " + rowNum + ": '" + fieldName + "' is required.");
        }
        try {
            if (cell.getCellType() == CellType.NUMERIC) {
                return (long) cell.getNumericCellValue();
            }
            return Long.parseLong(cell.getStringCellValue().trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(
                    "Row " + rowNum + ": '" + fieldName + "' must be a numeric ID, got '" +
                    cell.toString() + "'.");
        }
    }

    private boolean isRowEmpty(Row row) {
        if (row == null) return true;
        for (Cell cell : row) {
            if (cell != null && cell.getCellType() != CellType.BLANK) {
                String v = cellStr(row, cell.getColumnIndex());
                if (v != null && !v.isBlank()) return false;
            }
        }
        return true;
    }

    private String blankToNull(String val) {
        return (val == null || val.isBlank()) ? null : val;
    }
}
