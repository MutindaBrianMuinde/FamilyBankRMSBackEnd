package co.ke.emtechhousee.emtr.Utils.ReconMgt.Data.ReconMgt;

import lombok.*;

import java.io.Serializable;
import java.util.Date;

@ToString
@Getter @Setter
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class KenyaAirtimeReconManagementData implements Serializable {
    @Builder.Default
    private Long id = null;
    @Builder.Default
    private Date reconDate = null;
    @Builder.Default
    private  String type = null;
    @Builder.Default
    private Boolean status = null;
    @Builder.Default
    private Integer kenyaAirtimeMatchedRecords = null;
    @Builder.Default
    private Integer kenyaAirtimeExceptionRecords = null;
    @Builder.Default
    private Integer KenyaAirtimeInvestigateRecords = null;
    @Builder.Default
    private Integer KenyaAirtimeSpillOverRecords = null;
    @Builder.Default
    private Integer KenyaAirtimeEBankingRecords = null;
    @Builder.Default
    private Integer KenyaAirtimeAutoReversedRecords = null;
}
