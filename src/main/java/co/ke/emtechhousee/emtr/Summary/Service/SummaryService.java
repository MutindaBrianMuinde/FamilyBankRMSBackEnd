package co.ke.emtechhousee.emtr.Summary.Service;

import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import co.ke.emtechhousee.emtr.Reports.SummaryExcelStyles;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.models.GlMaintenance;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.Utils.Consants.CONSTANTS;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.WorkbookUtil;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class SummaryService {

    private final GlMaintenanceRepository glMaintenanceRepo;

    public byte[] generateSummaryExcel(Date reconDate, Long moduleId, String moduleName) throws Exception {

        List<GlMaintenance> activeGls =
                glMaintenanceRepo.findActiveReconciliationGlsManagedUnderModuleType(moduleId);

        if (activeGls.isEmpty()) {
            throw new IllegalStateException("No active reconciliation GLs found for this module");
        }

        Workbook workbook = new XSSFWorkbook();
        SummaryExcelStyles styles = new SummaryExcelStyles(workbook);

        for (GlMaintenance gl : activeGls) {
            Sheet sheet = workbook.createSheet(gl.getGlNumber());

            int rowIdx = 0;

            // ================= HEADER =================
            Row dateRow = sheet.createRow(rowIdx++);
            dateRow.setHeightInPoints(26);
            createCell(dateRow, 0, "STATEMENT DATE", styles.headerLabel);
            createCell(dateRow, 1, new SimpleDateFormat("dd/MM/yyyy").format(reconDate), styles.headerValue);

            Row glNoRow = sheet.createRow(rowIdx++);
            glNoRow.setHeightInPoints(26);
            createCell(glNoRow, 0, "GL NO", styles.headerLabel);
            createCell(glNoRow, 1, gl.getGlNumber(), styles.headerValue);

            Row glNameRow = sheet.createRow(rowIdx++);
            glNameRow.setHeightInPoints(26);
            createCell(glNameRow, 0, "GL NAME", styles.headerLabel);
            createCell(glNameRow, 1, gl.getGlName(), styles.headerValue);

            rowIdx++;

            // ================= BALANCE SUMMARY =================
            Row glBalanceRow = sheet.createRow(rowIdx++);
            createCell(glBalanceRow, 0, "GL BALANCE", styles.headerLabel);
            createAmount(glBalanceRow, 3, -688_647.00, styles.amount);

            Row reconciledGlBalanceRow = sheet.createRow(rowIdx++);
            createCell(reconciledGlBalanceRow, 0, "RECONCILED GL BALANCE", styles.headerLabel);
            createAmount(reconciledGlBalanceRow, 3, 699_383.00, styles.amount);

            Row varianceRow = sheet.createRow(rowIdx++);
            createCell(varianceRow, 0, "RECONCILED VARIANCE", styles.headerLabel);
            createAmount(varianceRow, 3, 0.00, styles.variance);

            rowIdx += 2;


            createCell(sheet.createRow(rowIdx++), 0, "ADD CREDIT IN STATEMENT NOT IN GL", styles.sectionHeader);

            Row tableHeader = sheet.createRow(rowIdx++);
            createCell(tableHeader, 0, "Date", styles.tableHeader);
            createCell(tableHeader, 1, "Ref No", styles.tableHeader);
            createCell(tableHeader, 2, "Narration", styles.tableHeader);
            createCell(tableHeader, 3, "Amount", styles.tableHeader);
            createCell(tableHeader, 4, "Ageing", styles.tableHeader);

            // Dummy rows
            for (int i = 0; i < 3; i++) {
                Row r = sheet.createRow(rowIdx++);
                createCell(r, 0, "16/01/26", null);
                createCell(r, 1, "753607459", null);
                createCell(r, 2, "Dummy Narration", null);
                createAmount(r, 3, 1_500.00 + i * 500, styles.amount);
            }

            rowIdx++;

            // ================= SECTION: LESS DEBIT IN STATEMENT =================
            createCell(sheet.createRow(rowIdx++), 0,
                    "LESS DEBIT IN STATEMENT NOT IN LEDGER", styles.sectionHeader);

            Row emptyHeader = sheet.createRow(rowIdx++);
            createCell(emptyHeader, 0, "Date", styles.tableHeader);
            createCell(emptyHeader, 1, "Ref No", styles.tableHeader);
            createCell(emptyHeader, 2, "Narration", styles.tableHeader);
            createCell(emptyHeader, 3, "Amount", styles.tableHeader);


            sheet.setColumnWidth(0, 40 * 256);
            sheet.setColumnWidth(1, 40 * 256);
            sheet.setColumnWidth(2, 40 * 256);
            sheet.setColumnWidth(3, 40 * 256);
            sheet.setColumnWidth(4, 40 * 256);
        }

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        workbook.write(out);
        workbook.close();

        return out.toByteArray();
    }

    private void createCell(Row row, int col, String value, CellStyle style) {
        Cell cell = row.createCell(col);
        cell.setCellValue(value);
        if (style != null) cell.setCellStyle(style);
    }

    private void createAmount(Row row, int col, double value, CellStyle style) {
        Cell cell = row.createCell(col);
        cell.setCellValue(value);
        if (style != null) cell.setCellStyle(style);
    }

}
