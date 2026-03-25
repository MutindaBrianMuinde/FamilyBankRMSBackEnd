package co.ke.emtechhousee.emtr.Utils.ReconMgt.DTO;


import co.ke.emtechhousee.emtr.Utils.ReconMgt.Enum.ReconMgtStatus;
import lombok.*;

import java.io.Serializable;
import java.util.List;

@ToString
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class ReconMgtData implements Serializable {
    private Long id;
    private String reconDate;
    private ReconMgtStatus status;
    private String moduleName;
    private Long moduleTypeId;
    private String startTime;
    private String endTime;
    private Long processingTimeSeconds;
    private Long glCount;
    private String initiatedBy;
    private Long retryCount;
    private String processType;
    private String reconType;
    private String sessionName;
    private List<GLReconMgtData> glReconMgts;
}
