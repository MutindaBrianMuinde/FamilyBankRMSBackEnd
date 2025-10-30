package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

public class ReconTypeConfigValidator {

    // Define your globally required columns (adjust as needed)  depending on recontype
    private static final List<String> REQUIRED_COLUMNS = Arrays.asList(
            "glAccount", "accountNumber", "tranDate", "tranId", "tranType",
            "valueDate", "tranAmount", "tranParticular", "tranParticular2", "transactionCurrency", "accountCurrency", "refNum",
            "tranRemarks", "rate", "solId", "tranEventCode", "invoiceId", "consumerId",
            "paymentTrackingId", "channel", "refCurrency", "branchCode", "finResponseCode", "tranStatus"
    );

    // Checks if the column name is a date type column to require format validation
    private static boolean isDateColumn(String columnName) {
        return "tranDate".equalsIgnoreCase(columnName)
               || "valueDate".equalsIgnoreCase(columnName);
    }

    // Validates columns based on mandatory and format
    public static void validateFileTypeColumns(Map<String, ProductsConfig.Column> columns,
                                               String product, String recontype, String fileType) {

        if (columns == null || columns.isEmpty()) {
            throw new IllegalArgumentException("Columns must be defined for product: " + product +
                                               ", recontype: " + recontype + ", fileType: " + fileType);
        }

        for (String requiredColumn : REQUIRED_COLUMNS) {
            ProductsConfig.Column col = columns.get(requiredColumn);

            boolean isMandatory = true;

            if (col == null) {
                throw new IllegalArgumentException("Required column '" + requiredColumn + "' missing for product: " + product +
                                                   ", recontype: " + recontype + ", fileType: " + fileType);
            }

            if (col != null) {
                isMandatory = col.isMandatory();
            }

            if (isMandatory) {
                if (col == null) {
                    throw new IllegalArgumentException("Mandatory column '" + requiredColumn + "' missing for product: " + product +
                                                       ", recontype: " + recontype + ", fileType: " + fileType);
                }
                if (isDateColumn(requiredColumn)) {
                    if (col.getFormat() == null || col.getFormat().isEmpty()) {
                        throw new IllegalArgumentException("Date format must be defined for date column '" + requiredColumn +
                                                           "' for product: " + product + ", recontype: " + recontype + ", fileType: " + fileType);
                    }
                }
            } else {
                // optional column missing - skip or log warning
                if (col != null && isDateColumn(requiredColumn) && (col.getFormat() == null || col.getFormat().isEmpty())) {
                    System.out.println("Warning: Optional date column '" + requiredColumn +
                                       "' missing format for product: " + product + ", recontype: " + recontype + ", fileType: " + fileType);
                }
            }
        }
    }
}
