package co.ke.emtechhousee.emtr.FloatRecon.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BranchConfigDTO {

    private Long id;

    @NotBlank(message = "Branch name is required")
    private String branchName;

    /** Primary M-Pesa store code in the core file for the float/retail side. */
    @NotBlank(message = "Float code is required")
    private String floatCode;

    /** Primary M-Pesa store code in the core file for the super-agency side. */
    @NotBlank(message = "Super agency code is required")
    private String superAgencyCode;

    /** Primary M-Pesa store name for the float/retail side. */
    private String floatMpesaName;

    /** Primary M-Pesa store name for the super-agency side. */
    private String superAgencyMpesaName;

    /**
     * Optional EXT entries for the FLOAT side (0-N).
     * Each entry has an extCode and extMpesaName.
     * Their balances are summed with the main float balance during reconciliation.
     */
    @Builder.Default
    private List<BranchExtEntryDTO> floatExtEntries = new ArrayList<>();

    /**
     * Optional EXT entries for the SUPER-AGENCY side (0-N).
     * Their balances are summed with the main super-agency balance during reconciliation.
     */
    @Builder.Default
    private List<BranchExtEntryDTO> superAgencyExtEntries = new ArrayList<>();

    @NotNull(message = "Module type ID is required")
    private Long moduleTypeId;

    private String moduleTypeName;

    private Boolean status;

    private String createdBy;
}
