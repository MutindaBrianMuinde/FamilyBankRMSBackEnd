package co.ke.emtechhousee.emtr.FloatRecon.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BranchConfigDTO {

    private Long id;

    /**
     * Branch code from core files (0=HO, 1=Kiambu, 2=Githunguri, etc.)
     * This is the key used to match balances from the core CSV files.
     */
    @NotNull(message = "Branch code is required")
    private Integer branchCode;

    @NotBlank(message = "Branch name is required")
    private String branchName;

    /** Primary M-Pesa store code for the float/retail side. */
    private String floatCode;

    /** Primary M-Pesa store code for the super-agency side. */
    private String superAgencyCode;

    /** Primary M-Pesa store name for the float/retail side. */
    private String floatMpesaName;

    /** Primary M-Pesa store name for the super-agency side. */
    private String superAgencyMpesaName;

    /**
     * Additional M-Pesa store codes/names for the FLOAT side.
     * All float stores (main + EXT) are summed and compared against core balance.
     */
    @Builder.Default
    private List<BranchExtEntryDTO> floatExtEntries = new ArrayList<>();

    /**
     * Additional M-Pesa store codes/names for the SUPER-AGENCY side.
     * All SA stores (main + EXT) are summed and compared against core balance.
     */
    @Builder.Default
    private List<BranchExtEntryDTO> superAgencyExtEntries = new ArrayList<>();

    @NotNull(message = "Module type ID is required")
    private Long moduleTypeId;

    private String moduleTypeName;

    private Boolean status;

    private String createdBy;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;

    private String updatedBy;
}
