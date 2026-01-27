package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig;

import lombok.extern.slf4j.Slf4j;

import java.util.List;
import java.util.Map;


@Slf4j
public class ReconTypeConfigValidator {

    public static void validateFileTypeColumnsWithMapper(Map<String, ProductsConfig.Column> columns,
                                                         Long glMaintenanceId,
                                                         DynamicColumnMapper columnMapper) {
        if (columns == null || columns.isEmpty()) {
            throw new IllegalArgumentException("Columns must be defined for GL: " + glMaintenanceId);
        }

        // Validate that all configured columns exist in TransactionRecord
        List<String> invalidColumns = columnMapper.validateColumns(columns);
        if (!invalidColumns.isEmpty()) {
            String invalidColsList = String.join(", ", invalidColumns);
            log.warn("GL {}: The following columns are not recognized in TransactionRecord: {}",
                    glMaintenanceId, invalidColsList);
            log.warn("Available columns: {}", columnMapper.getAllAvailableColumns());
            // Don't throw - just warn. Allows for flexible column additions.
        }

        // Validate mandatory columns
        for (Map.Entry<String, ProductsConfig.Column> entry : columns.entrySet()) {
            String columnName = entry.getKey();
            ProductsConfig.Column col = entry.getValue();

            if (col.isMandatory()) {
                // Validate column exists in TransactionRecord
                if (!columnMapper.isValidColumn(columnName)) {
                    throw new IllegalArgumentException(
                            String.format("Mandatory column '%s' is not a valid TransactionRecord field for GL: %d",
                                    columnName, glMaintenanceId)
                    );
                }

                // Validate date columns have format
                if (columnMapper.isDateColumn(columnName)) {
                    if (col.getFormat() == null || col.getFormat().isEmpty()) {
                        throw new IllegalArgumentException(
                                String.format("Date format must be defined for date column '%s' in GL: %d",
                                        columnName, glMaintenanceId)
                        );
                    }
                }
            }
        }

        log.info("GL {}: Successfully validated {} columns against TransactionRecord",
                glMaintenanceId, columns.size());
    }
}
