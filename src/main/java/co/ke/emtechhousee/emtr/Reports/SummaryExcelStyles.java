package co.ke.emtechhousee.emtr.Reports;

import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.*;

import java.awt.Color;

public class SummaryExcelStyles {

    public final CellStyle headerLabel;
    public final CellStyle headerValue;
    public final CellStyle amount;
    public final CellStyle sectionHeader;
    public final CellStyle tableHeader;
    public final CellStyle variance;

    public SummaryExcelStyles(Workbook wb) {

        // Fonts
        Font bold14 = wb.createFont();
        bold14.setBold(true);
        bold14.setFontHeightInPoints((short) 14);

        Font bold12 = wb.createFont();
        bold12.setBold(true);

        // Custom blue #00B0F0
        XSSFColor blue = new XSSFColor(
                new Color(0, 176, 240),
                ((XSSFWorkbook) wb).getStylesSource().getIndexedColors()
        );

        // Header label
        headerLabel = wb.createCellStyle();
        headerLabel.setFont(bold14);

        // Header value
        headerValue = wb.createCellStyle();
        headerValue.setFont(bold14);

        // Amount
        amount = wb.createCellStyle();
        amount.setFont(bold12);
        amount.setAlignment(HorizontalAlignment.RIGHT);
        amount.setDataFormat(wb.createDataFormat().getFormat("#,##0.00"));

        // Section header (blue bar)
        XSSFCellStyle section = (XSSFCellStyle) wb.createCellStyle();
        section.setFont(bold12);
        section.setFillForegroundColor(blue);
        section.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        section.setAlignment(HorizontalAlignment.LEFT);
        sectionHeader = section;

        // Table header
        XSSFCellStyle table = (XSSFCellStyle) wb.createCellStyle();
        table.setFont(bold12);
        table.setFillForegroundColor(blue);
        table.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        table.setBorderBottom(BorderStyle.THIN);
        tableHeader = table;

        // Variance
        variance = wb.createCellStyle();
        variance.setFont(bold12);
        variance.setAlignment(HorizontalAlignment.RIGHT);
        variance.setFillForegroundColor(IndexedColors.LIGHT_ORANGE.getIndex());
        variance.setFillPattern(FillPatternType.SOLID_FOREGROUND);
    }
}
