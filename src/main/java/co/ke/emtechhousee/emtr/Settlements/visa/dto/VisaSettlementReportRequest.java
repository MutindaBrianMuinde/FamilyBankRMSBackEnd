package co.ke.emtechhousee.emtr.Settlements.visa.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.*;

import java.math.BigDecimal;

/**
 * Request DTO for generating a Visa Settlement Report.
 *
 * POST /api/visa-settlements/report/generate
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VisaSettlementReportRequest {

    /** Module type ID — must be configured as VISASETTLEMENTS reconType */
    @NotNull(message = "moduleTypeId is required")
    private Long moduleTypeId;

    /** Settlement date in yyyy-MM-dd format */
    @NotBlank(message = "settlementDate is required (yyyy-MM-dd)")
    private String settlementDate;

    /**
     * USD to KES exchange rate for this settlement date.
     * Used to convert USD VSS entries to KES equivalents in the summary.
     * Example: 129.50
     */
    @NotNull(message = "fxRateUsdKes is required")
    @Positive(message = "fxRateUsdKes must be positive")
    private BigDecimal fxRateUsdKes;

    /**
     * Optional batch number override for the IBOS posting batch.
     * Defaults to "0050" if not provided.
     */
    private String batchNumber;

    /**
     * Optional report filename prefix.
     * Defaults to "VisaSettlement_{settlementDate}"
     */
    private String filenamePrefix;
}
