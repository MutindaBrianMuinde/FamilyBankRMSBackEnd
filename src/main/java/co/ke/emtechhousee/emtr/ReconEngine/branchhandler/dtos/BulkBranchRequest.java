package co.ke.emtechhousee.emtr.ReconEngine.branchhandler.dtos;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

import java.util.List;


@Getter
@Setter
public class BulkBranchRequest {
    @NotNull(message = "GL ID is required")
    private Long glMaintenanceId;

    @NotEmpty(message = "At least one branch must be selected")
    private List<Long> branchIds;
}
