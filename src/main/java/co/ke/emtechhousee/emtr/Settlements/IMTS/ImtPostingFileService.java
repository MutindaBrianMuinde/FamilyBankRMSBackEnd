package co.ke.emtechhousee.emtr.Settlements.IMTS;

import co.ke.emtechhousee.emtr.Settlements.configurations.GlConfigs.enums.ApprovalStatus;
import co.ke.emtechhousee.emtr.Settlements.configurations.GlConfigs.enums.ConfigType;
import co.ke.emtechhousee.emtr.Settlements.configurations.GlConfigs.repository.SettlementGlConfigRepository;
import co.ke.emtechhousee.emtr.Settlements.configurations.branches.Branch;
import co.ke.emtechhousee.emtr.Settlements.configurations.branches.BranchRepository;
import co.ke.emtechhousee.emtr.Settlements.configurations.branches.enums.BranchType;
import co.ke.emtechhousee.emtr.Settlements.shared.dto.PostingFileResult;
import co.ke.emtechhousee.emtr.Settlements.shared.dto.SettlementProcessRequest;
import co.ke.emtechhousee.emtr.Settlements.shared.model.DailySettlementSummary;
import co.ke.emtechhousee.emtr.Settlements.shared.model.Settlements;
import co.ke.emtechhousee.emtr.Settlements.shared.repository.DailySettlementSummaryRepository;
import co.ke.emtechhousee.emtr.Settlements.shared.repository.SettlementRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceValidationException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.xssf.usermodel.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.Random;

/**
 * Generates the bank-upload posting file (.xlsx) for IMT modules
 * (MoneyGram and Western Union).
 *
 * Format: 20 columns per row (cols 0-18 = data, col 19 = "~~END~~" with red bg)
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ImtPostingFileService {

    private final SettlementRepository                settlementRepository;
    private final SettlementGlConfigRepository        settlementGlConfigRepository;
    private final GlMaintenanceRepository             glMaintenanceRepository;
    private final BranchRepository                    branchRepository;
    private final DailySettlementSummaryRepository    dailySettlementSummaryRepository;

    private static final DateTimeFormatter INPUT_FMT  = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter DATE_FMT   = DateTimeFormatter.ofPattern("dd/MMM/yyyy");
    private static final DateTimeFormatter PERIOD_FMT = DateTimeFormatter.ofPattern("MMM");

    private static final String XLSX_CONTENT_TYPE = "application/vnd.ms-excel.sheet.macroEnabled.12";

    private static final String[] HEADERS = {
            "SOURCE_CODE", "BATCH_NO", "BRANCH_CODE", "CURR_NO", "UPLOAD_STAT",
            "FIN_CYCLE", "PERIOD_CODE", "CCY_CD", "INITIATION_DATE", "AMOUNT",
            "LCY_EQUIVALENT", "EXCH_RATE", "ACCOUNT", "ACCOUNT_BRANCH",
            "TXN_CODE", "DR_CR", "VALUE_DATE", "ADDL_TEXT", "INSTRUMENT_NO"
    };

    @Transactional(readOnly = true)
    public PostingFileResult generate(SettlementProcessRequest request, ModuleType moduleType) {

        // 1. Parse settlement date
        LocalDate settlementDate;
        try {
            settlementDate = LocalDate.parse(request.getSettlementDate(), INPUT_FMT);
        } catch (Exception e) {
            throw new ResourceValidationException(
                    "Invalid settlementDate format. Expected yyyy-MM-dd.");
        }
        Date parsedDate = java.sql.Date.valueOf(settlementDate);

        // 2. Fetch settlement records
        List<Settlements> records = settlementRepository
                .findByModuleAndDate(moduleType.getId(), parsedDate);
        if (records.isEmpty()) {
            throw new ResourceValidationException(
                    "No settlement records found for module " + moduleType.getModuleName()
                    + " on " + request.getSettlementDate()
                    + ". Please process settlement first.");
        }

        // 3. Resolve currency from active GL maintenance
        List<GlMaintenance> glList = glMaintenanceRepository
                .findActiveReconciliationGlsManagedUnderModuleType(moduleType.getId());
        if (glList.isEmpty()) {
            throw new ResourceValidationException(
                    "No active GL Maintenance linked to module: " + moduleType.getModuleName());
        }
        String currency = glList.get(0).getCurrency().getCurrencyName();

        // 4. Resolve settlement GL account (SETTLEMENT type, APPROVED)
        String settlementAccount = settlementGlConfigRepository
                .findByModuleType_Id(moduleType.getId())
                .stream()
                .filter(c -> c.getApprovalStatus() == ApprovalStatus.APPROVED)
                .filter(c -> c.getConfigType() == ConfigType.SETTLEMENT)
                .map(c -> c.getGlAccount())
                .findFirst()
                .orElseThrow(() -> new ResourceValidationException(
                        "No approved SETTLEMENT GL Config found for module "
                        + moduleType.getModuleName()
                        + ". Please configure and approve a Settlement account"
                        + " before generating the posting file."));

        // 5. Derived date strings
        String dateStr    = DATE_FMT.format(settlementDate);
        String finCycle   = "FY" + settlementDate.getYear();
        String periodCode = PERIOD_FMT.format(settlementDate).toUpperCase();

        // 6. Fetch locTotal from daily settlement summary for the H/O totals row
        DailySettlementSummary daySummary = dailySettlementSummaryRepository
                .findFirstByModuleType_IdAndSettlementDate(moduleType.getId(), parsedDate)
                .orElse(null);
        BigDecimal hoTotal = daySummary != null && daySummary.getLocTotal() != null
                ? daySummary.getLocTotal() : null;
        if (hoTotal == null) {
            log.warn("No DailySettlementSummary (locTotal) found for moduleTypeId={} date={} — H/O row will be omitted",
                    moduleType.getId(), request.getSettlementDate());
        }

        // 7. Random 4-digit batch number (same for all rows in this run)
        String batchNo = String.format("%04d", new Random().nextInt(10000));

        // 8. Build XLSX workbook
        byte[] fileBytes = buildXlsx(
                records, moduleType.getId(), currency, settlementAccount,
                dateStr, finCycle, periodCode, batchNo,
                moduleType.getModuleName(), hoTotal);

        String filename = "imt_posting_"
                + moduleType.getModuleName().toLowerCase().replace(" ", "_")
                + "_" + request.getSettlementDate() + ".xlsm";

        log.info("Generated IMT posting file for module {} on {}: {} data rows",
                moduleType.getModuleName(), request.getSettlementDate(), records.size());

        return new PostingFileResult(fileBytes, filename, XLSX_CONTENT_TYPE);
    }

    // ── Private helpers ──────────────────────────────────────────────────────

    private byte[] buildXlsx(List<Settlements> records, Long moduleTypeId,
                              String currency, String settlementAccount,
                              String dateStr, String finCycle, String periodCode,
                              String batchNo, String moduleName, BigDecimal hoTotal) {
        InputStream templateStream = getClass().getClassLoader()
                .getResourceAsStream("templates/sample_posting_batch.xlsm");
        if (templateStream == null) {
            throw new ResourceValidationException(
                    "Posting file template not found. Please contact system admin.");
        }
        try (templateStream; XSSFWorkbook workbook = new XSSFWorkbook(templateStream)) {
            while (workbook.getNumberOfSheets() > 0) workbook.removeSheetAt(0);
            XSSFSheet sheet = workbook.createSheet("POSTING");

            // Red fill style (plain)
            XSSFCellStyle redStyle = workbook.createCellStyle();
            redStyle.setFillForegroundColor(
                    new XSSFColor(new byte[]{(byte) 0xFF, (byte) 0x00, (byte) 0x00}, null));
            redStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);

            // Red fill + bold font (used for header row)
            XSSFFont boldFont = workbook.createFont();
            boldFont.setBold(true);
            XSSFCellStyle redBoldStyle = workbook.createCellStyle();
            redBoldStyle.setFillForegroundColor(
                    new XSSFColor(new byte[]{(byte) 0xFF, (byte) 0x00, (byte) 0x00}, null));
            redBoldStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            redBoldStyle.setFont(boldFont);

            // Row 0: title row — END immediately after the title cell (col 1)
            XSSFRow row0 = sheet.createRow(0);
            row0.createCell(0).setCellValue("FBLIVE.DETB_UPLOAD_DETAIL");
            XSSFCell endTitle = row0.createCell(1);
            endTitle.setCellValue("~~END~~");
            endTitle.setCellStyle(redStyle);

            // Row 1: column header row (all cells red)
            XSSFRow row1 = sheet.createRow(1);
            for (int i = 0; i < HEADERS.length; i++) {
                XSSFCell cell = row1.createCell(i);
                cell.setCellValue(HEADERS[i]);
                cell.setCellStyle(redBoldStyle);
            }
            XSSFCell endHeader = row1.createCell(19);
            endHeader.setCellValue("~~END~~");
            endHeader.setCellStyle(redBoldStyle);

            // Data rows
            int rowIdx  = 2;
            int counter = 1;
            for (Settlements s : records) {
                String branchCode = resolveBranchCode(s, moduleTypeId);
                String amount     = formatAmount(s.getSettlementAmount());

                XSSFRow row = sheet.createRow(rowIdx++);
                setCell(row,  0, "EXTSYS");
                setCell(row,  1, batchNo);
                setCell(row,  2, "000");
                setCell(row,  3, String.valueOf(counter++));
                setCell(row,  4, "0");
                setCell(row,  5, finCycle);
                setCell(row,  6, periodCode);
                setCell(row,  7, currency);
                setCell(row,  8, dateStr);
                setCell(row,  9, amount);
                setCell(row, 10, amount);
                setCell(row, 11, "1");
                setCell(row, 12, settlementAccount);
                setCell(row, 13, branchCode);
                setCell(row, 14, "ATA");
                setCell(row, 15, s.getPartTranType() != null ? s.getPartTranType() : "");
                setCell(row, 16, dateStr);
                setCell(row, 17, s.getTransParticular() != null ? s.getTransParticular() : "");
                setCell(row, 18, "");
                XSSFCell endData = row.createCell(19);
                endData.setCellValue("~~END~~");
                endData.setCellStyle(redStyle);
            }

            // Trailing H/O settlement totals row
            // Uses the Branch with type=BRANCH and branchCode="000" for the H/O GL account.
            // Amount comes from DailySettlementSummary.locTotal for the processing date.
            Branch hosBranch = branchRepository
                    .findFirstByTypeAndBranchCodeAndModuleType_Id(BranchType.BRANCH, "000", moduleTypeId)
                    .orElseThrow(() -> new ResourceValidationException(
                            "No H/O branch (type=BRANCH, branchCode='000') configured for module '"
                            + moduleName + "'. Please maintain the H/O branch before generating the posting file."));
            if (hoTotal != null) {
                String netStr = formatAmount(hoTotal);
                XSSFRow hoRow = sheet.createRow(rowIdx++);
                setCell(hoRow,  0, "EXTSYS");
                setCell(hoRow,  1, batchNo);
                setCell(hoRow,  2, "000");
                setCell(hoRow,  3, String.valueOf(counter));
                setCell(hoRow,  4, "0");
                setCell(hoRow,  5, finCycle);
                setCell(hoRow,  6, periodCode);
                setCell(hoRow,  7, currency);
                setCell(hoRow,  8, dateStr);
                setCell(hoRow,  9, netStr);
                setCell(hoRow, 10, netStr);
                setCell(hoRow, 11, "1");
                setCell(hoRow, 12, hosBranch.getSettlementAccount());
                setCell(hoRow, 13, "000");
                setCell(hoRow, 14, "ATA");
                setCell(hoRow, 15, hoTotal.compareTo(BigDecimal.ZERO) >= 0 ? "C" : "D");
                setCell(hoRow, 16, dateStr);
                setCell(hoRow, 17, "H/O SETT " + moduleName + " " + dateStr);
                setCell(hoRow, 18, "");
                XSSFCell endHo = hoRow.createCell(19);
                endHo.setCellValue("~~END~~");
                endHo.setCellStyle(redStyle);
            }

            // Trailing END row — all 20 columns filled with "~~END~~" on red background
            XSSFRow trailingRow = sheet.createRow(rowIdx);
            for (int col = 0; col <= 19; col++) {
                XSSFCell cell = trailingRow.createCell(col);
                cell.setCellValue("~~END~~");
                cell.setCellStyle(redStyle);
            }

            ByteArrayOutputStream out = new ByteArrayOutputStream();
            workbook.write(out);
            return out.toByteArray();

        } catch (ResourceValidationException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error building IMT posting XLSX: {}", e.getMessage(), e);
            throw new RuntimeException("Failed to build posting file: Please contact system admin for support", e);
        }
    }

    /**
     * Resolves the posting branch code for a settlement row.
     * <ol>
     *   <li>Primary: {@code legacyId} → {@code Branch.legacyCode} → {@code Branch.branchCode}</li>
     *   <li>Fallback: {@code branchName} → {@code Branch.name} → {@code Branch.branchCode}</li>
     *   <li>Last resort: {@code Settlements.branchCode} as stored</li>
     * </ol>
     */
    private String resolveBranchCode(Settlements s, Long moduleTypeId) {
        if (s.getLegacyId() != null && !s.getLegacyId().isBlank()) {
            Optional<Branch> byLegacy = branchRepository
                    .findFirstByLegacyCodeIgnoreCaseAndModuleType_Id(s.getLegacyId(), moduleTypeId);
            if (byLegacy.isPresent()) {
                return byLegacy.get().getBranchCode();
            }
        }
        if (s.getBranchName() != null && !s.getBranchName().isBlank()) {
            Optional<Branch> byName = branchRepository
                    .findFirstByNameIgnoreCaseAndModuleType_Id(s.getBranchName(), moduleTypeId);
            if (byName.isPresent()) {
                return byName.get().getBranchCode();
            }
        }
        return s.getBranchCode() != null ? s.getBranchCode() : "";
    }

    private void setCell(XSSFRow row, int col, String value) {
        row.createCell(col).setCellValue(value != null ? value : "");
    }

    private String formatAmount(BigDecimal v) {
        return (v == null ? BigDecimal.ZERO : v)
                .setScale(2, java.math.RoundingMode.HALF_UP)
                .toPlainString();
    }
}
