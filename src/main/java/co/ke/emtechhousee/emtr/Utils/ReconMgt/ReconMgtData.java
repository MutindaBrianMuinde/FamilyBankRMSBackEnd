package co.ke.emtechhousee.emtr.Utils.ReconMgt;


import jakarta.persistence.Column;
import lombok.*;

import java.io.Serializable;
import java.time.Instant;
import java.util.Date;

@ToString
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class ReconMgtData implements Serializable {
    private String reconDate;
    private ReconMgtStatus status;
    private String moduleName;
    private Long moduleTypeId;
    private String startTime;
    private String endTime;
    private Long processingTimeSeconds;
    private Integer totalRecords;
    private Integer manualMatched;
    private Integer totalMatches;
    private Integer totalNonMatched;
    private String initiatedBy;
    private Long retryCount;
    private String processType;
    private String reconType;
}
