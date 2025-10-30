package co.ke.emtechhousee.emtr.Utils.ReconMgt.Data.Http.Response;

import co.ke.emtechhousee.emtr.Utils.ReconMgt.Data.ReconMgt.KenyaAirtimeReconManagementData;
import lombok.*;
import org.springframework.http.HttpStatus;

import java.io.Serializable;
import java.util.List;

@ToString
@Getter @Setter
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class KenyaAirtimeReconManagementResponse implements Serializable {
    @Builder.Default
    private Integer status = HttpStatus.NOT_FOUND.value();

    @Builder.Default
    private String message = HttpStatus.NOT_FOUND.getReasonPhrase();

    @Builder.Default
    private List<KenyaAirtimeReconManagementData> data = null;

}
