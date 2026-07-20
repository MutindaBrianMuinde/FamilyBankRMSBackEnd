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
    public final CellStyle varianceAlert;
    public final CellStyle branchSeparator;

    public SummaryExcelStyles(Workbook wb) {

        Font bold11 = wb.createFont();
        bold11.setBold(true);
        bold11.setFontHeightInPoints((short) 11);

        Font bold12 = wb.createFont();
        bold12.setBold(true);
        bold12.setFontHeightInPoints((short) 11);

        // SXSSF workbooks delegate styles to their inner XSSF workbook — unwrap to reach it
        XSSFWorkbook xssfWorkbook = wb instanceof org.apache.poi.xssf.streaming.SXSSFWorkbook streaming
                ? streaming.getXSSFWorkbook()
                : (XSSFWorkbook) wb;
        XSSFColor blue = new XSSFColor(
                new Color(0, 176, 240),
                xssfWorkbook.getStylesSource().getIndexedColors()
        );

        headerLabel = wb.createCellStyle();
        headerLabel.setFont(bold11);
        headerLabel.setWrapText(true);
        headerLabel.setShrinkToFit(true);
        headerLabel.setVerticalAlignment(VerticalAlignment.CENTER);

        headerValue = wb.createCellStyle();
        headerValue.setFont(bold11);
        headerValue.setWrapText(true);
        headerValue.setShrinkToFit(true);
        headerValue.setVerticalAlignment(VerticalAlignment.CENTER);

        amount = wb.createCellStyle();
        amount.setFont(bold12);
        amount.setAlignment(HorizontalAlignment.RIGHT);
        amount.setShrinkToFit(true);
        amount.setDataFormat(wb.createDataFormat().getFormat("#,##0.00"));


        XSSFCellStyle section = (XSSFCellStyle) wb.createCellStyle();
        section.setFont(bold12);
        section.setAlignment(HorizontalAlignment.LEFT);
        section.setWrapText(true);
        sectionHeader = section;

        XSSFCellStyle table = (XSSFCellStyle) wb.createCellStyle();
        table.setFont(bold12);
        table.setWrapText(true);
        table.setFillForegroundColor(blue);
        table.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        table.setBorderBottom(BorderStyle.THIN);
        tableHeader = table;

        variance = wb.createCellStyle();
        variance.setFont(bold12);
        variance.setAlignment(HorizontalAlignment.RIGHT);
        variance.setShrinkToFit(true);
        variance.setDataFormat(wb.createDataFormat().getFormat("#,##0.00"));
        variance.setFillForegroundColor(IndexedColors.LIGHT_ORANGE.getIndex());
        variance.setFillPattern(FillPatternType.SOLID_FOREGROUND);

        Font whiteBold12 = wb.createFont();
        whiteBold12.setBold(true);
        whiteBold12.setFontHeightInPoints((short) 11);
        whiteBold12.setColor(IndexedColors.WHITE.getIndex());

        varianceAlert = wb.createCellStyle();
        varianceAlert.setFont(whiteBold12);
        varianceAlert.setAlignment(HorizontalAlignment.RIGHT);
        varianceAlert.setShrinkToFit(true);
        varianceAlert.setDataFormat(wb.createDataFormat().getFormat("#,##0.00"));
        varianceAlert.setFillForegroundColor(IndexedColors.RED.getIndex());
        varianceAlert.setFillPattern(FillPatternType.SOLID_FOREGROUND);

        branchSeparator = wb.createCellStyle();
        branchSeparator.setFillForegroundColor(IndexedColors.LIGHT_YELLOW.getIndex());
        branchSeparator.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        branchSeparator.setBorderTop(BorderStyle.THIN);
        branchSeparator.setBorderBottom(BorderStyle.THIN);
    }
}
