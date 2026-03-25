package co.ke.emtechhousee.emtr.FloatRecon.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BranchConfigDTO {

    private Long id;

    @NotBlank(message = "Branch name is required")
    private String branchName;

    /**
     * The account/code that appears in the core file for this branch's float balance.
     * Your FloatCoreFileReader will match rows using this code.
     */
    @NotBlank(message = "Float code is required")
    private String floatCode;

    /**
     * The account/code that appears in the core file for this branch's super-agency balance.
     * Your FloatCoreFileReader will match rows using this code.
     */
    @NotBlank(message = "Super agency code is required")
    private String superAgencyCode;

    /** M-Pesa name for the float store of this branch. */
    private String floatMpesaName;

    /** M-Pesa name for the super-agency store of this branch. */
    private String superAgencyMpesaName;

    /**
     * M-Pesa store code for the EXT account (branches with 3 codes, e.g. Kiambu EXT).
     */
    private String extCode;

    /**
     * M-Pesa store name for the EXT account.
     */
    private String extMpesaName;

    @NotNull(message = "Module type ID is required")
    private Long moduleTypeId;

    private String moduleTypeName;

    private Boolean status;

    private String createdBy;
}

