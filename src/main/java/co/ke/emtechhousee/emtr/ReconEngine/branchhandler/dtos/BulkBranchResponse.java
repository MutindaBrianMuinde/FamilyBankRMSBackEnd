package co.ke.emtechhousee.emtr.ReconEngine.branchhandler.dtos;

import lombok.Builder;
import lombok.Getter;

import java.util.List;

@Getter
@Builder
public class BulkBranchResponse {
    private final Long glMaintenanceId;
    private final String glName;
    private final String glNumber;
    private final int totalRequested;
    private final int existingLinkedCount;
    private final int newLinkedCount;
    private final List<ReconBranchListItem> newLinked;
    private final List<ReconBranchListItem> existingLinked;
}
