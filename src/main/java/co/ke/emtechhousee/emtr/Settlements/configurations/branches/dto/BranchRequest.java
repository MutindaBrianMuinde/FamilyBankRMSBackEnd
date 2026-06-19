package co.ke.emtechhousee.emtr.Settlements.configurations.branches.dto;

import co.ke.emtechhousee.emtr.Settlements.configurations.branches.enums.BranchType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class BranchRequest {
    @NotBlank(message = "Name is required")
    @Size(max = 150, message = "Name must be at most 150 characters")
    private String name;

    @NotBlank(message = "Branch code is required")
    @Size(max = 50, message = "Branch code must be at most 50 characters")
    private String branchCode;

    @Size(max = 50, message = "Legacy code must be at most 50 characters")
    private String legacyCode;

    @Size(max = 50, message = "Terminal Id must be at most 50 characters")
    private String terminalId;

    @NotBlank(message = "Settlement account is required")
    @Size(max = 100, message = "Settlement account must be at most 100 characters")
    private String settlementAccount;

    @Size(max = 100, message = "Commission account must be at most 100 characters")
    private String commissionAccount;

    @Size(max = 100, message = "Fx gain account must be at most 100 characters")
    private String fxgainAccount;

    @Size(max = 100, message = "Shared account must be at most 100 characters")
    private String sharedAccount;

    @NotBlank(message = "Currency is required")
    @Size(max = 20, message = "Currency must be at most 20 characters")
    private String currency;

    @NotNull(message = "Subsidiary id is required")
    private Long subsidiaryId;

    private Long moduleTypeId;

    private List<Long> moduleTypeIds;

    @NotNull(message = "Branch type is required")
    private BranchType type;

    @NotBlank(message = "Special rate flag is required")
    @Pattern(regexp = "^(Y|N)$", message = "Special rate flag must be Y or N")
    private String isSpecialRate; //Y or N

    @Size(max = 50, message = "Special rate code must be at most 50 characters")
    private String specialRateCode;

    private Boolean isHeadOffice = false;
}
