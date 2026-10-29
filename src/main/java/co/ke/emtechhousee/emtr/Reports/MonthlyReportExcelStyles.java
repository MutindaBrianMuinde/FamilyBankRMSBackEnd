package co.ke.emtechhousee.emtr.Reports;

import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.awt.Color;


public class MonthlyReportExcelStyles {

    public final CellStyle headerLabel;
    public final CellStyle amount;
    public final CellStyle tableHeader;
    public final CellStyle boxedLabel;
    public final CellStyle boxedAmount;
    public final CellStyle boxedAmountAlert;

    public MonthlyReportExcelStyles(Workbook wb) {
        Font bold = wb.createFont();
        bold.setBold(true);
        bold.setFontHeightInPoints((short) 11);

        Font whiteBold = wb.createFont();
        whiteBold.setBold(true);
        whiteBold.setFontHeightInPoints((short) 11);
        whiteBold.setColor(IndexedColors.WHITE.getIndex());

        XSSFWorkbook xssfWorkbook = wb instanceof org.apache.poi.xssf.streaming.SXSSFWorkbook streaming
                ? streaming.getXSSFWorkbook()
                : (XSSFWorkbook) wb;
        XSSFColor headerBlue = new XSSFColor(
                new Color(0, 176, 240),
                xssfWorkbook.getStylesSource().getIndexedColors()
        );

        short amountFormat = wb.createDataFormat().getFormat("#,##0.00");

        headerLabel = wb.createCellStyle();
        headerLabel.setFont(bold);
        headerLabel.setWrapText(true);
        headerLabel.setShrinkToFit(true);
        headerLabel.setVerticalAlignment(VerticalAlignment.CENTER);

        amount = wb.createCellStyle();
        amount.setFont(bold);
        amount.setAlignment(HorizontalAlignment.RIGHT);
        amount.setShrinkToFit(true);
        amount.setDataFormat(amountFormat);

        XSSFCellStyle tableHeaderStyle = (XSSFCellStyle) wb.createCellStyle();
        tableHeaderStyle.setFont(whiteBold);
        tableHeaderStyle.setWrapText(true);
        tableHeaderStyle.setFillForegroundColor(headerBlue);
        tableHeaderStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        tableHeaderStyle.setBorderBottom(BorderStyle.THIN);
        tableHeader = tableHeaderStyle;

        boxedLabel = wb.createCellStyle();
        boxedLabel.setFont(bold);
        boxedLabel.setWrapText(true);
        boxedLabel.setShrinkToFit(true);
        boxedLabel.setVerticalAlignment(VerticalAlignment.CENTER);
        applyThinBox(boxedLabel);

        boxedAmount = wb.createCellStyle();
        boxedAmount.setFont(bold);
        boxedAmount.setAlignment(HorizontalAlignment.RIGHT);
        boxedAmount.setShrinkToFit(true);
        boxedAmount.setDataFormat(amountFormat);
        applyThinBox(boxedAmount);

        boxedAmountAlert = wb.createCellStyle();
        boxedAmountAlert.setFont(whiteBold);
        boxedAmountAlert.setAlignment(HorizontalAlignment.RIGHT);
        boxedAmountAlert.setShrinkToFit(true);
        boxedAmountAlert.setDataFormat(amountFormat);
        boxedAmountAlert.setFillForegroundColor(IndexedColors.RED.getIndex());
        boxedAmountAlert.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        applyThinBox(boxedAmountAlert);
    }

    private void applyThinBox(CellStyle style) {
        style.setBorderTop(BorderStyle.THIN);
        style.setBorderBottom(BorderStyle.THIN);
        style.setBorderLeft(BorderStyle.THIN);
        style.setBorderRight(BorderStyle.THIN);
    }
}
