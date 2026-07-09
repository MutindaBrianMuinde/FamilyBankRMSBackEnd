package co.ke.emtechhousee.emtr.ReconEngine.branchhandler.dtos;


import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
public class UpdateRequest {

    @NotBlank(message = "Branch name is required")
    @Size(max = 150)
    private String name;
    @NotBlank(message = "Branch code is required")
    @Size(max = 50)
    private String branchCode;

    // Nullable — if null, leave existing GLs untouched;
    // if empty list, unlink all; if populated, replace all linked GLs
    private List<Long> glMaintenanceIds;

    @NotBlank(message = "Branch email is required")
    private String branchEmail;
    @NotBlank(message = "First name is required")
    private String firstName;
    @NotBlank(message = "Last name is required")
    private String lastName;
}
