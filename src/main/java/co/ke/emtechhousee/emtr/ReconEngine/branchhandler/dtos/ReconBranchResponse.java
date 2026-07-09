package co.ke.emtechhousee.emtr.ReconEngine.branchhandler.dtos;

import co.ke.emtechhousee.emtr.ReconEngine.branchhandler.models.ReconBranches;
import lombok.Getter;
import java.util.List;
import java.util.stream.Collectors;

@Getter
public class ReconBranchResponse {

    private final Long id;
    private final String name;
    private final String branchCode;
    private final List<GlMaintenanceSummary> glMaintenances;

    public ReconBranchResponse(ReconBranches branch) {
        this.id = branch.getId();
        this.name = branch.getName();
        this.branchCode = branch.getBranchCode();
        this.glMaintenances = branch.getGlMaintenances() != null
                ? branch.getGlMaintenances().stream()
                .map(GlMaintenanceSummary::new)
                .collect(Collectors.toList())
                : List.of();
    }
}