package co.ke.emtechhousee.emtr.Utils.GlobalFileReader;

import co.ke.emtechhousee.emtr.Settlements.MoneyGram.dto.IMTTransactionRecord;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.repository.FileConfigRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.repository.GlMaintenanceRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Repository.SourceLocationRepository;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions.FileCorruptedException;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions.FileNotFoundException;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.exceptions.FileReaderException;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.components.TransactionFilePreview;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.utils.GlobalFileReaderUtilities;
import org.apache.poi.ss.usermodel.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.List;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.*;

/**
 * Unit tests for {@link IMTFilesReader#processXLSXActivityFile(File)}.
 *
 * <p>Each test builds an in-memory XSSFWorkbook, writes it to a temp file,
 * and then asserts the parsing behaviour. No Spring context is needed.
 *
 * <p>Run with: {@code ./gradlew test --tests "*.IMTFilesReaderTest"}
 */
@ExtendWith(MockitoExtension.class)
class IMTFilesReaderTests {

    private static final Logger log = LoggerFactory.getLogger(IMTFilesReaderTests.class);


    // ─── Mocked Spring dependencies (not exercised by processXLSXActivityFile) ─

    @Mock private FileConfigRepository      fileConfigRepository;
    @Mock private ModuleTypeRepo            moduleTypeRepo;
    @Mock private GlMaintenanceRepository   glMaintenanceRepository;
    @Mock private SourceLocationRepository  sourceLocationRepository;
    @Mock private TransactionFilePreview    transactionFilePreview;
    @Mock private GlobalFileReaderUtilities fileReaderUtilities;

    @InjectMocks
    private IMTFilesReader reader;

    // ─── Column index constants (mirrors production constants) ───────────────

    // B=1 C=2  D=3 E=4 F=5 G=6  H=7 I=8  K=10
    // X=23  Y=24 Z=25 AA=26  AC=28 AD=29 AE=30  AG=32 AH=33  AJ=35

    // ─── Tests ───────────────────────────────────────────────────────────────

    @Test
    @DisplayName("Happy path: valid rows are parsed into correct records")
    void happyPath_validFile_returnsCorrectRecords() throws IOException {
        File xlsx = buildXlsx(sheet -> {
            writeHeader(sheet);
            Row r1 = dataRow(sheet, 1);
            cell(r1, 1,  "23/03/2026"); // tranDate B
            cell(r1, 3,  "IMT-0001");   // tranId D
            cell(r1, 7,  "REF-ABC");    // tranRef H
            cell(r1, 10, "CREDIT");     // tranType K
            cell(r1, 23, 1000.50);      // baseAmount X
            cell(r1, 24, 15.00);        // feeAmount Y
            cell(r1, 28, 200.00);       // fxAmount AC
            cell(r1, 32, 5.00);         // commAmount AG
            cell(r1, 35, 1220.50);      // totalAmount AJ

            Row r2 = dataRow(sheet, 2);
            cell(r2, 1,  "24-03-2026");
            cell(r2, 3,  "IMT-0002");
            cell(r2, 7,  "REF-DEF");
            cell(r2, 10, "DEBIT");
            cell(r2, 23, 500.00);
            cell(r2, 24, 10.00);
            cell(r2, 28, 0.00);
            cell(r2, 32, 2.50);
            cell(r2, 35, 512.50);
        });

        List<IMTTransactionRecord> records = reader.processXLSXActivityFile(xlsx);

        // Log all records (as requested)
        records.forEach(r -> log.info("Record: {}", r));

        assertThat(records).hasSize(2);

        IMTTransactionRecord first = records.get(0);
        assertThat(first.getTranId()).isEqualTo("IMT-0001");
        assertThat(first.getTranRef()).isEqualTo("REF-ABC");
        assertThat(first.getTranType()).isEqualTo("CREDIT");
        assertThat(first.getTranDate()).isNotNull();
        assertThat(first.getBaseAmount()).isEqualByComparingTo(new BigDecimal("1000.5"));
        assertThat(first.getFeeAmount()).isEqualByComparingTo(new BigDecimal("15.0"));
        assertThat(first.getFxAmount()).isEqualByComparingTo(new BigDecimal("200.0"));
        assertThat(first.getCommAmount()).isEqualByComparingTo(new BigDecimal("5.0"));
        assertThat(first.getTotalAmount()).isEqualByComparingTo(new BigDecimal("1220.5"));
        // unmapped fields must be null
        assertThat(first.getLegacyid()).isNull();
        assertThat(first.getBranchName()).isNull();
        assertThat(first.getBranchCode()).isNull();
    }

    @Test
    @DisplayName("Merged cells: value in second candidate column is picked up")
    void mergedCells_valueInSecondCandidateColumn_isPickedUp() throws IOException {
        File xlsx = buildXlsx(sheet -> {
            writeHeader(sheet);
            Row row = dataRow(sheet, 1);

            // tranDate merged B–C: value sits in C (col 2), B is blank
            cell(row, 2,  "2026-03-23"); // C  (B left blank = simulates merge remainder)

            // tranId merged D–G: value sits in F (col 5)
            cell(row, 5,  "MERGE-TXN");  // F

            // tranRef in I (col 8) only
            cell(row, 8,  "REF-MERGED"); // I

            cell(row, 10, "CREDIT");
            cell(row, 23, 750.00);
            cell(row, 35, 750.00);

            // add actual merge regions to make it realistic
            sheet.addMergedRegion(new CellRangeAddress(1, 1, 1, 2));  // B1:C1
            sheet.addMergedRegion(new CellRangeAddress(1, 1, 3, 6));  // D1:G1
        });

        List<IMTTransactionRecord> records = reader.processXLSXActivityFile(xlsx);
        records.forEach(r -> log.info("Merged-cell record: {}", r));

        assertThat(records).hasSize(1);
        assertThat(records.get(0).getTranId()).isEqualTo("MERGE-TXN");
        assertThat(records.get(0).getTranRef()).isEqualTo("REF-MERGED");
        assertThat(records.get(0).getTranDate()).isNotNull();
    }

    @Test
    @DisplayName("Empty rows between data rows are silently skipped")
    void emptyRows_areSkipped() throws IOException {
        File xlsx = buildXlsx(sheet -> {
            writeHeader(sheet);

            Row r1 = dataRow(sheet, 1);
            cell(r1, 1, "01/01/2026");
            cell(r1, 3, "TXN-A");
            cell(r1, 35, 100.00);

            // row 2: intentionally left empty (no data → skipped)

            Row r3 = dataRow(sheet, 3);
            cell(r3, 1, "02/01/2026");
            cell(r3, 3, "TXN-B");
            cell(r3, 35, 200.00);
        });

        List<IMTTransactionRecord> records = reader.processXLSXActivityFile(xlsx);
        records.forEach(r -> log.info("Record (empty-row test): {}", r));

        assertThat(records).hasSize(2);
        assertThat(records).extracting(IMTTransactionRecord::getTranId)
                           .containsExactly("TXN-A", "TXN-B");
    }

    @Test
    @DisplayName("Blank (null) amounts are returned as null – not an error")
    void blankAmounts_returnNull() throws IOException {
        File xlsx = buildXlsx(sheet -> {
            writeHeader(sheet);
            Row row = dataRow(sheet, 1);
            cell(row, 1, "01/01/2026");
            cell(row, 3, "TXN-BLANK");
            // X, Y, AC, AG, AJ all left blank
        });

        List<IMTTransactionRecord> records = reader.processXLSXActivityFile(xlsx);
        records.forEach(r -> log.info("Record (blank amounts): {}", r));

        assertThat(records).hasSize(1);
        IMTTransactionRecord r = records.get(0);
        assertThat(r.getBaseAmount()).isNull();
        assertThat(r.getFeeAmount()).isNull();
        assertThat(r.getFxAmount()).isNull();
        assertThat(r.getCommAmount()).isNull();
        assertThat(r.getTotalAmount()).isNull();
    }

    @Test
    @DisplayName("Non-numeric amount cell throws FileCorruptedException")
    void nonNumericAmount_throwsFileCorrupted() throws IOException {
        File xlsx = buildXlsx(sheet -> {
            writeHeader(sheet);
            Row row = dataRow(sheet, 1);
            cell(row, 1,  "01/01/2026");
            cell(row, 3,  "TXN-ERR");
            cell(row, 23, "N/A"); // baseAmount = text → should blow up
        });

        assertThatThrownBy(() -> reader.processXLSXActivityFile(xlsx))
                .isInstanceOf(FileCorruptedException.class)
                .hasMessageContaining("File corrupted")
                .hasMessageContaining("baseAmount");
    }

    @Test
    @DisplayName("Malformed date string throws FileReaderException")
    void malformedDate_throwsFileReaderException() throws IOException {
        File xlsx = buildXlsx(sheet -> {
            writeHeader(sheet);
            Row row = dataRow(sheet, 1);
            cell(row, 1, "not-a-date"); // tranDate = garbage
            cell(row, 3, "TXN-DATE-ERR");
        });

        assertThatThrownBy(() -> reader.processXLSXActivityFile(xlsx))
                .isInstanceOf(FileReaderException.class)
                .hasMessageContaining("Invalid date value");
    }

    @Test
    @DisplayName("File not found throws FileNotFoundException")
    void fileNotFound_throwsFileNotFoundException() {
        File ghost = new File("/tmp/does_not_exist_imt_12345.xlsx");
        assertThatThrownBy(() -> reader.processXLSXActivityFile(ghost))
                .isInstanceOf(FileNotFoundException.class)
                .hasMessageContaining("File not found");
    }

    @Test
    @DisplayName("null file reference throws FileNotFoundException")
    void nullFile_throwsFileNotFoundException() {
        assertThatThrownBy(() -> reader.processXLSXActivityFile(null))
                .isInstanceOf(FileNotFoundException.class);
    }

    @Test
    @DisplayName("Thousand-separated amount strings are parsed correctly")
    void thousandSeparatorAmounts_parsedCorrectly() throws IOException {
        File xlsx = buildXlsx(sheet -> {
            writeHeader(sheet);
            Row row = dataRow(sheet, 1);
            cell(row, 1,  "01/01/2026");
            cell(row, 3,  "TXN-COMMA");
            cell(row, 23, "1,250,000.75"); // baseAmount with commas
            cell(row, 35, "1,250,000.75");
        });

        List<IMTTransactionRecord> records = reader.processXLSXActivityFile(xlsx);
        records.forEach(r -> log.info("Record (comma amounts): {}", r));

        assertThat(records).hasSize(1);
        assertThat(records.get(0).getBaseAmount())
                .isEqualByComparingTo(new BigDecimal("1250000.75"));
    }

    @Test
    @DisplayName("Fee amount read from second candidate column (Z=25) when Y is blank")
    void feeAmount_readFromSecondCandidateColumn() throws IOException {
        File xlsx = buildXlsx(sheet -> {
            writeHeader(sheet);
            Row row = dataRow(sheet, 1);
            cell(row, 1,  "01/01/2026");
            cell(row, 3,  "TXN-FEE");
            cell(row, 25, 9.99);  // Z (Y left blank)
            cell(row, 35, 9.99);
        });

        List<IMTTransactionRecord> records = reader.processXLSXActivityFile(xlsx);
        assertThat(records.get(0).getFeeAmount()).isEqualByComparingTo(new BigDecimal("9.99"));
    }

    @Test
    @DisplayName("Multiple date formats are accepted")
    void multipleDateFormats_allAccepted() throws IOException {
        String[] dates = {"23/03/2026", "2026-03-23", "23-03-2026", "23 Mar 2026", "20260323"};

        for (String dateStr : dates) {
            File xlsx = buildXlsx(sheet -> {
                writeHeader(sheet);
                Row row = dataRow(sheet, 1);
                cell(row, 1, dateStr);
                cell(row, 3, "TXN-DATE-FMT");
            });
            List<IMTTransactionRecord> records = reader.processXLSXActivityFile(xlsx);
            assertThat(records.get(0).getTranDate())
                    .as("Date format '%s' should be accepted", dateStr)
                    .isNotNull();
            log.info("Accepted date format '{}' → {}", dateStr, records.get(0).getTranDate());
        }
    }

    // ─── Workbook builder helpers ─────────────────────────────────────────────

    /** Create a temp .xlsx file populated by the given sheet populator. */
    private static File buildXlsx(Consumer<Sheet> populator) throws IOException {
        File temp = File.createTempFile("imt_test_", ".xlsx");
        temp.deleteOnExit();
        try (XSSFWorkbook wb = new XSSFWorkbook();
             FileOutputStream fos = new FileOutputStream(temp)) {
            populator.accept(wb.createSheet("Activity"));
            wb.write(fos);
        }
        return temp;
    }

    /** Write a generic header row at index 0 (will be skipped by the reader). */
    private static void writeHeader(Sheet sheet) {
        Row h = sheet.createRow(0);
        h.createCell(1).setCellValue("Tran Date");
        h.createCell(3).setCellValue("Transaction ID");
        h.createCell(7).setCellValue("Reference");
        h.createCell(10).setCellValue("Type");
        h.createCell(23).setCellValue("Base Amount");
        h.createCell(35).setCellValue("Total Amount");
    }

    /** Create a data row at the given index without any pre-set cells. */
    private static Row dataRow(Sheet sheet, int rowIndex) {
        return sheet.createRow(rowIndex);
    }

    private static void cell(Row row, int col, String value) {
        row.createCell(col).setCellValue(value);
    }

    private static void cell(Row row, int col, double value) {
        row.createCell(col).setCellValue(value);
    }
}
