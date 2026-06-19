package co.ke.emtechhousee.emtr.Settlements.configurations.branches.dto;

 import co.ke.emtechhousee.emtr.Settlements.configurations.branches.enums.BranchType;
 import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class BranchResponse {

	private Long id;
	private String name;
	private String branchCode;
	private String legacyCode;
	private String terminalId;
	private String settlementAccount;
	private String commissionAccount;
	private String fxgainAccount;
	private String sharedAccount;
	private String currency;
	private String status;
	private Long subsidiaryId;
	private String subsidiaryName;
	private Long moduleTypeId;
	private String moduleTypeName;
	private List<Long> moduleTypeIds;
	private List<String> moduleTypeNames;
	private BranchType type;
	private String isSpecialRate;
	private String specialRateCode;
	private Boolean isHeadOffice;
	private String createdBy;
	private LocalDateTime createdDate;
	private String updatedBy;
	private LocalDateTime updatedDate;
	private String verifiedBy;
	private LocalDateTime verifiedDate;
}
