package co.ke.emtechhousee.emtr.FloatRecon.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.Date;

/**
 * Response DTO returned after a float reconciliation run.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FloatReconResultDTO {

    private Long id;
    private Long moduleTypeId;
    private String moduleTypeName;
    private Date reconDate;

    // Core side
    private BigDecimal superAgencyBalance;
    private BigDecimal floatBalance;

    // Third-party side
    private BigDecimal mpesaFloat;
    private BigDecimal mpesaSuperAgencyFloat;

    // Computed variances
    private BigDecimal floatVariance;
    private BigDecimal superAgencyVariance;

    /**
     * MATCHED | VARIANCE | PARTIAL
     */
    private String reconStatus;
    private String remarks;
}

