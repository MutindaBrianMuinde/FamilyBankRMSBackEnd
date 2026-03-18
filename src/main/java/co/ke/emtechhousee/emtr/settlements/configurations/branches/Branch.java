package co.ke.emtechhousee.emtr.settlements.configurations.branches;

import co.ke.emtechhousee.emtr.settlements.configurations.branches.enums.BranchType;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Entity
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "branches")
public class Branch {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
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

    private String createdBy;
    private LocalDateTime createdDate;

    private String updatedBy;
    private LocalDateTime updatedDate;

    private String verifiedBy;
    private LocalDateTime verifiedDate;
}
