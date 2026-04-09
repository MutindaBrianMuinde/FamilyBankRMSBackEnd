package co.ke.emtechhousee.emtr.Settlements.configurations.branches.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BranchUploadResult {

    private int totalRows;
    private int successCount;
    private int failureCount;
    private List<RowResult> rows;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RowResult {
        /** 1-based row number in the uploaded sheet (row 1 = header, so data starts at 2) */
        private int rowNumber;
        /** Branch name or branch code from the row (for easy identification) */
        private String identifier;
        private String status; // SUCCESS | FAILED
        private String error;
    }
}
