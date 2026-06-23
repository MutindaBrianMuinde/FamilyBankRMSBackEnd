package co.ke.emtechhousee.emtr.ReconEngine.branchhandler.dtos;

import co.ke.emtechhousee.emtr.ReconEngine.branchhandler.models.ReconBranches;
import lombok.Getter;

@Getter
public class ReconBranchListItem {

    private final Long id;
    private final String name;
    private final String branchCode;
    private final int glCount;

    public ReconBranchListItem(ReconBranches branch) {
        this.id = branch.getId();
        this.name = branch.getName();
        this.branchCode = branch.getBranchCode();
        this.glCount = branch.getGlMaintenances() != null
                ? branch.getGlMaintenances().size()
                : 0;
    }
}