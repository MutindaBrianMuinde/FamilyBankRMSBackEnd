package co.ke.emtechhousee.emtr.Settlements.shared.dto;

import co.ke.emtechhousee.emtr.Settlements.IMTS.ImtSettlementService;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Request body for IMT Excel-report generation endpoints.
 *
 * <p>{@code imtType} must be {@code "MONEYGRAM"} or {@code "WESTERN_UNION"}.
 * {@code reportDir} is optional — defaults to
 * {@link ImtSettlementService#DEFAULT_REPORT_DIR}.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ImtReportRequest {

    /** GL Maintenance config ID (e.g. 6 for MG, 7 for WU). */
    private Long glMaintenanceId;

    /**
     * Date of the reconciliation run, {@code yyyy-MM-dd}.
     * For monthly reports this determines the year/month of the workbook.
     */
    private String reconDate;

    /** {@code "MONEYGRAM"} or {@code "WESTERN_UNION"}. */
    private String imtType;

    /** Optional output directory; trailing slash is normalised automatically. */
    private String reportDir;
}
