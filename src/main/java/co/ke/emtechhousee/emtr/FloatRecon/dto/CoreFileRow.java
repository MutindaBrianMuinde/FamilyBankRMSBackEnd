package co.ke.emtechhousee.emtr.FloatRecon.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * One row produced by FloatCoreFileReader — one per branch column found in the
 * treasury trial-balance file.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CoreFileRow {

    /** Branch name taken from the Excel header row */
    private String branchName;

    /** GL code used for the float row (e.g. A01040003) */
    private String floatGlCode;

    /** Float balance for this branch */
    private BigDecimal floatBalance;

    /** GL code used for the super-agency row (e.g. A01040007) */
    private String superAgencyGlCode;

    /** Super-agency balance for this branch */
    private BigDecimal superAgencyBalance;

    /** Float RRN — float_code taken from float_branch_config for this branch */
    private String floatRrn;

    /** Super-agency RRN — super_agency_code taken from float_branch_config for this branch */
    private String superAgencyRrn;
}
