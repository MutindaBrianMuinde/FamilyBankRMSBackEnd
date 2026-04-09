package co.ke.emtechhousee.emtr.Settlements.shared.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ImtReportRequest {
    private Long glMaintenanceId;

    /**
     * Date of the reconciliation run, {@code yyyy-MM-dd}.
     * Determines the year/month of the generated workbook.
     */
    private String reconDate;

    /** {@code "MONEYGRAM"} or {@code "WESTERN_UNION"}. */
    private String imtType;
}
