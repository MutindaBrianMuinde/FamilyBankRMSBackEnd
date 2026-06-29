package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FileValueBindingRequest {
    private Long id;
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
