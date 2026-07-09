package co.ke.emtechhousee.emtr.ReconEngine.branchhandler.services.bulkupload;

import co.ke.emtechhousee.emtr.ReconEngine.branchhandler.dtos.BranchImportResult;
import co.ke.emtechhousee.emtr.ReconEngine.branchhandler.dtos.BranchImportRow;
import co.ke.emtechhousee.emtr.ReconEngine.branchhandler.dtos.ReconBranchListItem;
import co.ke.emtechhousee.emtr.ReconEngine.branchhandler.models.ReconBranches;
import co.ke.emtechhousee.emtr.ReconEngine.branchhandler.repository.ReconBranchesRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.*;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class ExcelService {

    private static final String SHEET_NAME       = "Branch Data";
    private static final int    HEADER_ROW_INDEX = 0;
    private static final int    DATA_START_ROW   = 1;
    private static final int    COL_NAME         = 0;
    private static final int    COL_CODE         = 1;
    private static final int    COL_FIRST_NAME   = 2;
    private static final int    COL_LAST_NAME    = 3;
    private static final int    COL_EMAIL        = 4;
    private static final int    MAX_NAME_LEN     = 150;
    private static final int    MAX_CODE_LEN     = 50;

    private final ReconBranchesRepository reconBranchesRepository;
    public ByteArrayResource buildTemplate() {
        try (XSSFWorkbook wb = new XSSFWorkbook();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {

            buildInstructionsSheet(wb);
            buildDataSheet(wb);

            wb.write(out);
            return new ByteArrayResource(out.toByteArray());

        } catch (IOException e) {
            log.error("Failed to generate branch import template", e);
            throw new IllegalStateException("Could not generate Excel template", e);
        }
    }


    @Transactional
    public BranchImportResult importBranches(MultipartFile file) {
        validateFile(file);

        List<BranchImportRow>parsedRows = new ArrayList<>();
        List<BranchImportResult.RowError>errors = new ArrayList<>();
        int skippedCount = 0;

        try (InputStream is = file.getInputStream();
             Workbook wb   = WorkbookFactory.create(is)) {

            Sheet sheet = wb.getSheet(SHEET_NAME);
            if (sheet == null) {
                throw new IllegalArgumentException(
                        "Sheet '" + SHEET_NAME + "' not found. Use the official template.");
            }

            int totalRows = sheet.getLastRowNum();

            for (int i = DATA_START_ROW; i <= totalRows; i++) {
                Row row = sheet.getRow(i);
                int excelRow = i + 1;

                if (isBlankRow(row)) {
                    skippedCount++;
                    continue;
                }

                String name = extractString(row, COL_NAME);
                String code = extractString(row, COL_CODE);
                String firstName = extractString(row, COL_FIRST_NAME);
                String lastName = extractString(row, COL_LAST_NAME);
                String email = extractString(row, COL_EMAIL);

                Optional<String> rowError = validateRow(excelRow, name, code, firstName, lastName, email);
                if (rowError.isPresent()) {
                    errors.add(BranchImportResult.RowError.builder()
                            .rowNumber(excelRow)
                            .branchName(name)
                            .branchCode(code)
                            .firstName(firstName)
                            .lastName(lastName)
                            .branchEmail(email)
                            .reason(rowError.get())
                            .build());
                    continue;
                }

                parsedRows.add(new BranchImportRow(
                        excelRow,
                        name.trim(),
                        code.trim().toUpperCase(),
                        firstName.trim(),
                        lastName.trim(),
                        email.trim().toLowerCase()
                ));
            }

            errors.addAll(detectIntraFileDuplicates(parsedRows));

            Set<Integer> errorRows = new HashSet<>();
            errors.forEach(e -> errorRows.add(e.getRowNumber()));
            List<BranchImportRow> validRows = parsedRows.stream()
                    .filter(r -> !errorRows.contains(r.getRowNumber()))
                    .toList();

            List<ReconBranches> saved = persistRows(validRows, errors, errorRows);

            List<ReconBranchListItem> created = saved.stream()
                    .map(ReconBranchListItem::new)
                    .toList();

            log.info("Branch import complete: total={} success={} skipped={} failed={}",
                    totalRows, created.size(), skippedCount, errors.size());

            return BranchImportResult.builder()
                    .totalRowsRead(totalRows)
                    .successCount(created.size())
                    .skippedCount(skippedCount)
                    .failedCount(errors.size())
                    .created(created)
                    .errors(errors)
                    .build();

        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            log.error("Branch import failed", e);
            throw new IllegalStateException("Failed to process the uploaded file: " + e.getMessage(), e);
        }
    }

    private List<ReconBranches> persistRows(
            List<BranchImportRow> rows,
            List<BranchImportResult.RowError> errors,
            Set<Integer> errorRows) {

        List<ReconBranches> saved = new ArrayList<>();

        for (BranchImportRow row : rows) {
            try {
                if (reconBranchesRepository.existsByBranchCode(row.getBranchCode())) {
                    errors.add(BranchImportResult.RowError.builder()
                            .rowNumber(row.getRowNumber())
                            .branchName(row.getName())
                            .branchCode(row.getBranchCode())
                            .firstName(row.getFirstName())
                            .lastName(row.getLastName())
                            .branchEmail(row.getBranchEmail())
                            .reason("Branch code '" + row.getBranchCode() + "' already exists in the system")
                            .build());
                    errorRows.add(row.getRowNumber());
                    continue;
                }
                if (reconBranchesRepository.existsByNameIgnoreCase(row.getName())) {
                    errors.add(BranchImportResult.RowError.builder()
                            .rowNumber(row.getRowNumber())
                            .branchName(row.getName())
                            .branchCode(row.getBranchCode())
                            .firstName(row.getFirstName())
                            .lastName(row.getLastName())
                            .branchEmail(row.getBranchEmail())
                            .reason("Branch name '" + row.getName() + "' already exists in the system")
                            .build());
                    errorRows.add(row.getRowNumber());
                    continue;
                }

                ReconBranches branch = new ReconBranches();
                branch.setName(row.getName());
                branch.setBranchCode(row.getBranchCode());
                branch.setFirstName(row.getFirstName());
                branch.setLastName(row.getLastName());
                branch.setBranchEmail(row.getBranchEmail());
                branch.setGlMaintenances(new ArrayList<>());

                saved.add(reconBranchesRepository.save(branch));

            } catch (Exception e) {
                log.warn("Failed to save row {}: {}", row.getRowNumber(), e.getMessage());
                errors.add(BranchImportResult.RowError.builder()
                        .rowNumber(row.getRowNumber())
                        .branchName(row.getName())
                        .branchCode(row.getBranchCode())
                        .firstName(row.getFirstName())
                        .lastName(row.getLastName())
                        .branchEmail(row.getBranchEmail())
                        .reason("Database error: " + e.getMessage())
                        .build());
            }
        }

        return saved;
    }


    private void validateFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Upload file must not be empty");
        }
        String filename = file.getOriginalFilename();
        if (filename == null || !filename.toLowerCase().endsWith(".xlsx")) {
            throw new IllegalArgumentException("Only .xlsx files are accepted");
        }
    }

    private Optional<String> validateRow(int rowNum, String name, String code, String firstName, String lastName, String email) {
        if (name == null || name.isBlank()) {
            return Optional.of("Branch Name is required");
        }
        if (code == null || code.isBlank()) {
            return Optional.of("Branch Code is required");
        }
        if (firstName == null || firstName.isBlank()) {
            return Optional.of("First Name is required");
        }
        if (lastName == null || lastName.isBlank()) {
            return Optional.of("Last Name is required");
        }
        if (email == null || email.isBlank()) {
            return Optional.of("Branch Email is required");
        }
        if (name.length() > MAX_NAME_LEN) {
            return Optional.of("Branch Name exceeds " + MAX_NAME_LEN + " characters");
        }
        if (code.length() > MAX_CODE_LEN) {
            return Optional.of("Branch Code exceeds " + MAX_CODE_LEN + " characters");
        }
        return Optional.empty();
    }

    private List<BranchImportResult.RowError> detectIntraFileDuplicates(List<BranchImportRow> rows) {
        List<BranchImportResult.RowError> dupeErrors = new ArrayList<>();
        Map<String, Integer> seenNames = new LinkedHashMap<>();
        Map<String, Integer> seenCodes = new LinkedHashMap<>();

        for (BranchImportRow row : rows) {
            String normName = row.getName().toLowerCase();
            String normCode = row.getBranchCode().toUpperCase();

            if (seenNames.containsKey(normName)) {
                dupeErrors.add(BranchImportResult.RowError.builder()
                        .rowNumber(row.getRowNumber())
                        .branchName(row.getName())
                        .branchCode(row.getBranchCode())
                        .firstName(row.getFirstName())
                        .lastName(row.getLastName())
                        .branchEmail(row.getBranchEmail())
                        .reason("Duplicate Branch Name in this file — first seen at row " + seenNames.get(normName))
                        .build());
            } else {
                seenNames.put(normName, row.getRowNumber());
            }

            if (seenCodes.containsKey(normCode)) {
                dupeErrors.add(BranchImportResult.RowError.builder()
                        .rowNumber(row.getRowNumber())
                        .branchName(row.getName())
                        .branchCode(row.getBranchCode())
                        .firstName(row.getFirstName())
                        .lastName(row.getLastName())
                        .branchEmail(row.getBranchEmail())
                        .reason("Duplicate Branch Code in this file — first seen at row " + seenCodes.get(normCode))
                        .build());
            } else {
                seenCodes.put(normCode, row.getRowNumber());
            }
        }

        return dupeErrors;
    }


    private boolean isBlankRow(Row row) {
        if (row == null) return true;
        for (int c = COL_NAME; c <= COL_EMAIL; c++) {
            Cell cell = row.getCell(c);
            if (cell != null && cell.getCellType() != CellType.BLANK) {
                String val = getCellString(cell);
                if (val != null && !val.isBlank()) return false;
            }
        }
        return true;
    }

    private String extractString(Row row, int colIndex) {
        if (row == null) return null;
        Cell cell = row.getCell(colIndex);
        if (cell == null) return null;
        return getCellString(cell);
    }

    private String getCellString(Cell cell) {
        return switch (cell.getCellType()) {
            case STRING  -> cell.getStringCellValue().trim();
            case NUMERIC -> {
                double val = cell.getNumericCellValue();
                yield String.valueOf((long) val);
            }
            case BOOLEAN -> String.valueOf(cell.getBooleanCellValue());
            case FORMULA -> {
                try { yield cell.getStringCellValue().trim(); }
                catch (Exception e) { yield String.valueOf(cell.getNumericCellValue()); }
            }
            default -> null;
        };
    }

    private void buildInstructionsSheet(XSSFWorkbook wb) {
        XSSFSheet sheet = wb.createSheet("Instructions");
        sheet.setDisplayGridlines(false);

        XSSFCellStyle headerStyle = headerStyle(wb);
        XSSFCellStyle subHeaderStyle = subHeaderStyle(wb);
        XSSFCellStyle bodyStyle = bodyStyle(wb);
        XSSFCellStyle warnStyle = warnStyle(wb);

        sheet.addMergedRegion(new org.apache.poi.ss.util.CellRangeAddress(0, 0, 0, 3));
        XSSFRow r0 = sheet.createRow(0);
        r0.setHeightInPoints(36);
        setCell(r0, 0, "ReconBranch Bulk Import Template", headerStyle);

        sheet.addMergedRegion(new org.apache.poi.ss.util.CellRangeAddress(1, 1, 0, 3));
        XSSFRow r1 = sheet.createRow(1);
        r1.setHeightInPoints(20);
        setCell(r1, 0, "Family Bank · Reconciliation Engine", subHeaderStyle);

        String[][] instructions = {
                {"HOW TO USE THIS TEMPLATE", "header"},
                {"1. Switch to the 'Branch Data' sheet.", "body"},
                {"2. Fill in Branch Name, Branch Code, First Name, Last Name and Branch Email for each branch.", "body"},
                {"3. Do NOT modify the header row or column order.", "warn"},
                {"4. Branch Code must be unique — it will be stored in UPPERCASE if alphanumeric", "body"},
                {"5. GL assignments are done AFTER upload via the branch management UI.", "body"},
                {"6. Save the file and upload", "body"},
                {"", "blank"},
                {"FIELD RULES", "header"},
                {"Branch Name  ·  Required  ·  Max 150 characters", "body"},
                {"Branch Code  ·  Required  ·  Max 50 characters  ·  Must be unique  ·  Stored as UPPERCASE", "body"},
                {"First Name   ·  Required", "body"},
                {"Last Name    ·  Required", "body"},
                {"Branch Email ·  Required", "body"},
        };

        int rowNum = 3;
        for (String[] row : instructions) {
            if (row[0].isBlank()) { rowNum++; continue; }
            sheet.addMergedRegion(new org.apache.poi.ss.util.CellRangeAddress(rowNum, rowNum, 0, 3));
            XSSFRow r = sheet.createRow(rowNum);
            r.setHeightInPoints(18);
            XSSFCellStyle style = switch (row[1]) {
                case "header" -> headerStyle;
                case "warn"   -> warnStyle;
                default       -> bodyStyle;
            };
            setCell(r, 0, row[0], style);
            rowNum++;
        }

        for (int c = 0; c < 4; c++) sheet.setColumnWidth(c, 30 * 256);
    }

    private void buildDataSheet(XSSFWorkbook wb) {
        XSSFSheet sheet = wb.createSheet(SHEET_NAME);
        sheet.setDisplayGridlines(false);
        sheet.createFreezePane(0, 1);

        XSSFCellStyle colHeaderStyle = dataHeaderStyle(wb);
        XSSFCellStyle sampleStyle    = sampleStyle(wb);
        XSSFCellStyle inputStyle     = inputStyle(wb);
        XSSFCellStyle noteStyle      = noteStyle(wb);

        XSSFRow header = sheet.createRow(0);
        header.setHeightInPoints(28);
        setCell(header, COL_NAME, "Branch Name", colHeaderStyle);
        setCell(header, COL_CODE, "Branch Code", colHeaderStyle);
        setCell(header, COL_FIRST_NAME, "First Name", colHeaderStyle);
        setCell(header, COL_LAST_NAME, "Last Name", colHeaderStyle);
        setCell(header, COL_EMAIL, "Branch Email", colHeaderStyle);

        String[][] samples = {
                {"KIKUYU", "0123", "John", "Doe", "kikuyu@familybank.co.ke"},
                {"MLOLONGO", "0080", "Jane", "Smith", "mlolongo@familybank.co.ke"}
        };
        for (int i = 0; i < samples.length; i++) {
            XSSFRow r = sheet.createRow(i + 1);
            r.setHeightInPoints(18);
            setCell(r, COL_NAME, samples[i][0], sampleStyle);
            setCell(r, COL_CODE, samples[i][1], sampleStyle);
            setCell(r, COL_FIRST_NAME, samples[i][2], sampleStyle);
            setCell(r, COL_LAST_NAME, samples[i][3], sampleStyle);
            setCell(r, COL_EMAIL, samples[i][4], sampleStyle);
        }

        for (int i = 3; i < 103; i++) {
            XSSFRow r = sheet.createRow(i);
            r.setHeightInPoints(18);
            setCell(r, COL_NAME, "", inputStyle);
            setCell(r, COL_CODE, "", inputStyle);
            setCell(r, COL_FIRST_NAME, "", inputStyle);
            setCell(r, COL_LAST_NAME, "", inputStyle);
            setCell(r, COL_EMAIL, "", inputStyle);
        }

        sheet.addMergedRegion(new org.apache.poi.ss.util.CellRangeAddress(104, 104, 0, 4));
        XSSFRow noteRow = sheet.createRow(104);
        setCell(noteRow, 0,
                "⚠ Rows 2–3 are sample rows — clear or overwrite them. Blank rows are ignored on upload.",
                noteStyle);

        sheet.setColumnWidth(COL_NAME, 38 * 256);
        sheet.setColumnWidth(COL_CODE, 20 * 256);
        sheet.setColumnWidth(COL_FIRST_NAME, 25 * 256);
        sheet.setColumnWidth(COL_LAST_NAME, 25 * 256);
        sheet.setColumnWidth(COL_EMAIL, 35 * 256);
    }


    private XSSFCellStyle headerStyle(XSSFWorkbook wb) {
        XSSFCellStyle s = wb.createCellStyle();
        s.setFillForegroundColor(new XSSFColor(new byte[]{(byte)0x1F,(byte)0x4E,(byte)0x79}, null));
        s.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        s.setAlignment(HorizontalAlignment.CENTER);
        s.setVerticalAlignment(VerticalAlignment.CENTER);
        XSSFFont f = wb.createFont(); f.setColor(new XSSFColor(new byte[]{(byte)0xFF,(byte)0xFF,(byte)0xFF}, null));
        f.setBold(true); f.setFontName("Arial"); f.setFontHeightInPoints((short)13);
        s.setFont(f); return s;
    }

    private XSSFCellStyle subHeaderStyle(XSSFWorkbook wb) {
        XSSFCellStyle s = wb.createCellStyle();
        s.setFillForegroundColor(new XSSFColor(new byte[]{(byte)0x1F,(byte)0x4E,(byte)0x79}, null));
        s.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        s.setAlignment(HorizontalAlignment.CENTER);
        s.setVerticalAlignment(VerticalAlignment.CENTER);
        XSSFFont f = wb.createFont(); f.setColor(new XSSFColor(new byte[]{(byte)0xFF,(byte)0xFF,(byte)0xFF}, null));
        f.setItalic(true); f.setFontName("Arial"); f.setFontHeightInPoints((short)10);
        s.setFont(f); return s;
    }

    private XSSFCellStyle bodyStyle(XSSFWorkbook wb) {
        XSSFCellStyle s = wb.createCellStyle();
        s.setFillForegroundColor(new XSSFColor(new byte[]{(byte)0xFF,(byte)0xFF,(byte)0xFF}, null));
        s.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        s.setAlignment(HorizontalAlignment.LEFT);
        s.setVerticalAlignment(VerticalAlignment.CENTER);
        s.setIndention((short)1);
        XSSFFont f = wb.createFont(); f.setFontName("Arial"); f.setFontHeightInPoints((short)10);
        s.setFont(f); return s;
    }

    private XSSFCellStyle warnStyle(XSSFWorkbook wb) {
        XSSFCellStyle s = wb.createCellStyle();
        s.setFillForegroundColor(new XSSFColor(new byte[]{(byte)0xFF,(byte)0xF2,(byte)0xCC}, null));
        s.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        s.setAlignment(HorizontalAlignment.LEFT);
        s.setVerticalAlignment(VerticalAlignment.CENTER);
        s.setIndention((short)1);
        XSSFFont f = wb.createFont(); f.setFontName("Arial"); f.setFontHeightInPoints((short)10);
        s.setFont(f); return s;
    }

    private XSSFCellStyle dataHeaderStyle(XSSFWorkbook wb) {
        XSSFCellStyle s = wb.createCellStyle();
        s.setFillForegroundColor(new XSSFColor(new byte[]{(byte)0x1F,(byte)0x4E,(byte)0x79}, null));
        s.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        s.setAlignment(HorizontalAlignment.CENTER);
        s.setVerticalAlignment(VerticalAlignment.CENTER);
        setBorder(s, BorderStyle.THIN);
        XSSFFont f = wb.createFont(); f.setColor(new XSSFColor(new byte[]{(byte)0xFF,(byte)0xFF,(byte)0xFF}, null));
        f.setBold(true); f.setFontName("Arial"); f.setFontHeightInPoints((short)11);
        s.setFont(f); return s;
    }

    private XSSFCellStyle sampleStyle(XSSFWorkbook wb) {
        XSSFCellStyle s = wb.createCellStyle();
        s.setFillForegroundColor(new XSSFColor(new byte[]{(byte)0xF2,(byte)0xF2,(byte)0xF2}, null));
        s.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        s.setAlignment(HorizontalAlignment.LEFT);
        s.setVerticalAlignment(VerticalAlignment.CENTER);
        s.setIndention((short)1);
        setBorder(s, BorderStyle.THIN);
        XSSFFont f = wb.createFont(); f.setColor(new XSSFColor(new byte[]{(byte)0x80,(byte)0x80,(byte)0x80}, null));
        f.setItalic(true); f.setFontName("Arial"); f.setFontHeightInPoints((short)10);
        s.setFont(f); return s;
    }

    private XSSFCellStyle inputStyle(XSSFWorkbook wb) {
        XSSFCellStyle s = wb.createCellStyle();
        s.setFillForegroundColor(new XSSFColor(new byte[]{(byte)0xFF,(byte)0xFF,(byte)0xFF}, null));
        s.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        s.setAlignment(HorizontalAlignment.LEFT);
        s.setVerticalAlignment(VerticalAlignment.CENTER);
        s.setIndention((short)1);
        setBorder(s, BorderStyle.THIN);
        XSSFFont f = wb.createFont(); f.setFontName("Arial"); f.setFontHeightInPoints((short)10);
        s.setFont(f); return s;
    }

    private XSSFCellStyle noteStyle(XSSFWorkbook wb) {
        XSSFCellStyle s = wb.createCellStyle();
        s.setFillForegroundColor(new XSSFColor(new byte[]{(byte)0xFF,(byte)0xF2,(byte)0xCC}, null));
        s.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        s.setAlignment(HorizontalAlignment.LEFT);
        s.setVerticalAlignment(VerticalAlignment.CENTER);
        s.setIndention((short)1);
        XSSFFont f = wb.createFont(); f.setColor(new XSSFColor(new byte[]{(byte)0x7F,(byte)0x7F,(byte)0x7F}, null));
        f.setItalic(true); f.setFontName("Arial"); f.setFontHeightInPoints((short)9);
        s.setFont(f); return s;
    }

    private void setBorder(XSSFCellStyle s, BorderStyle bs) {
        s.setBorderTop(bs); s.setBorderBottom(bs);
        s.setBorderLeft(bs); s.setBorderRight(bs);
        XSSFColor grey = new XSSFColor(new byte[]{(byte)0xBF,(byte)0xBF,(byte)0xBF}, null);
        s.setTopBorderColor(grey); s.setBottomBorderColor(grey);
        s.setLeftBorderColor(grey); s.setRightBorderColor(grey);
    }

    private void setCell(XSSFRow row, int col, String value, XSSFCellStyle style) {
        XSSFCell cell = row.createCell(col);
        cell.setCellValue(value);
        cell.setCellStyle(style);
    }
}