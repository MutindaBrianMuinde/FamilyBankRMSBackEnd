package co.ke.emtechhousee.emtr.ReconEngine.branchhandler.dtos;

import lombok.Builder;
import lombok.Getter;

import java.util.List;

@Getter
@Builder
public class BranchImportResult {

    private final int totalRowsRead;
    private final int successCount;
    private final int skippedCount;
    private final int failedCount;
    private final List<ReconBranchListItem> created;
    private final List<RowError> errors;

    @Getter
    @Builder
    public static class RowError {
        private final int rowNumber;
        private final String branchName;
        private final String branchCode;
        private final String firstName;
        private final String lastName;
        private final String branchEmail;
        private final String reason;
    }
}