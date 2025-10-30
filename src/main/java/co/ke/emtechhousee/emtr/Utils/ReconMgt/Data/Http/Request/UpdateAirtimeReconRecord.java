package co.ke.emtechhousee.emtr.Utils.ReconMgt.Data.Http.Request;

import lombok.*;

import java.io.Serializable;
import java.util.Date;

@ToString
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class UpdateAirtimeReconRecord implements Serializable {
    private String type;
    private Date reconDate;
    private Boolean status;
}
