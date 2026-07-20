package co.ke.emtechhousee.emtr.Utils.Analytics;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReconSummaryDTO {
    private Long glMaintenanceId;
    private String glName;
    private String glNumber;
    private String stmtAcctNumber;
    private String currency;
    private String reconDate;
    private long totalCount;
    private BigDecimal totalAmount;
    private Map<String, StatusSummaryDTO> statusBreakdown;
    private List<VarianceBreakdownDTO> varianceBreakdown;
}