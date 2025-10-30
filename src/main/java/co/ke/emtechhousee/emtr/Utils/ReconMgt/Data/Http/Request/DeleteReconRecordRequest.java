package co.ke.emtechhousee.emtr.Utils.ReconMgt.Data.Http.Request;


import lombok.*;

import java.util.Date;

@ToString
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class DeleteReconRecordRequest {
    private  String type;
    private Date reconDate;
}
