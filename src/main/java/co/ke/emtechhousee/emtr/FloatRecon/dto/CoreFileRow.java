package co.ke.emtechhousee.emtr.FloatRecon.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * One row produced by FloatCoreFileReader — one per branch code found in the
 * core CSV balance files.
 * 
 * NEW STRUCTURE (2024):
 * - Float file (A01040003): contains branch codes and consolidated float balances
 * - Super Agency file (A01040007): contains branch codes and consolidated SA balances
 * - Both files are read and merged by branch code
 * - Key column: BRANCH_CODE (e.g., "001", "002", etc.)
 * - Balance column: LCY_CLOSING_AMOUNT
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CoreFileRow {

    /** Branch code from the core file (0=HO, 1=Kiambu, 2=Githunguri, etc.) */
    private Integer branchCode;

    /** Branch name (resolved from BranchConfig using branchCode, may be null initially) */
    private String branchName;

    /** GL code for float balance (A01040003) */
    private String floatGlCode;

    /** Consolidated float balance from core file (LCY_CLOSING_AMOUNT) */
    private BigDecimal floatBalance;

    /** GL code for super agency balance (A01040007) */
    private String superAgencyGlCode;

    /** Consolidated super agency balance from core file (LCY_CLOSING_AMOUNT) */
    private BigDecimal superAgencyBalance;
}
