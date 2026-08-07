package co.ke.emtechhousee.emtr.Utils.ReconMgt.DTO;

import lombok.*;

import java.io.Serializable;
import java.util.Map;

@ToString
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class GLReconMgtData implements Serializable {
    private Long id;
    private Long reconMgtId;
    private Long glMaintenanceId;
    private String glName;
    private String glNumber;
    private String glAccount;
    private Long totalRecords;
    private Long manualMatched;
    private Long totalMatches;
    private Long totalNonMatched;
    /** Per-status {count, amount, countPercentage} breakdown, parsed from GLReconMgt.analytics. */
    private Map<String, Object> analyticsSummary;
}
