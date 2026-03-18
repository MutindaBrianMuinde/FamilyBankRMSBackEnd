package co.ke.emtechhousee.emtr.settlements.configurations.branches.dto;

import co.ke.emtechhousee.emtr.settlements.configurations.branches.enums.BranchType;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class BranchRequest {
    private Long id;
    private String name;
    private String branchCode;
    private String legacyCode;
    private String settlementAccount;
    private String commissionAccount;
    private String fxgainAccount;
    private String sharedAccount;
    private String currency;
    private String status;
    private String subsidiaryId;
    private String moduleTypeId;
    private BranchType type;
    private String isSpecialRate; //Y or N
    private String specialRateCode;
}
