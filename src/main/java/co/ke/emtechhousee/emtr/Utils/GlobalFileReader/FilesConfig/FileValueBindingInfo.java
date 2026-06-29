package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.FilesConfig;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Runtime configuration for file-level value extraction.
 * Extracts a value from a specific location in the raw file and
 * injects it into every TransactionRecord's target field.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FileValueBindingInfo {
    private String targetField;
    private Integer sourceRow;
    private Integer sourceColIndex;
    private Integer sourceStartPosition;
    private Integer sourceEndPosition;
    private String regexPattern;
    private Integer regexGroup;
    private String description;
    private Boolean enabled;
}
