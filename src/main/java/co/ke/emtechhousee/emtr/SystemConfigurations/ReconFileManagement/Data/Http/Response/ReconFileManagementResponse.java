package co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileManagement.Data.Http.Response;

import co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileManagement.ReconFileManagement;
import lombok.*;
import org.springframework.http.HttpStatus;

import java.io.Serializable;
import java.util.List;

@ToString
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class ReconFileManagementResponse implements Serializable {
    @Builder.Default
    private Integer status = HttpStatus.NOT_FOUND.value();

    @Builder.Default
    private String message = HttpStatus.NOT_FOUND.getReasonPhrase();

    @Builder.Default
    private List<ReconFileManagement> data = null;
}
