package co.ke.emtechhousee.emtr.Utils.GLBalances.Data;

import co.ke.emtechhousee.emtr.Utils.GLBalances.Model.GLBalance;
import lombok.*;
import org.springframework.http.HttpStatus;

@ToString
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class GLBalanceResponse {
    @Builder.Default
    private Integer status = HttpStatus.NOT_FOUND.value();

    @Builder.Default
    private String message = HttpStatus.NOT_FOUND.getReasonPhrase();

    @Builder.Default
    private GLBalance data = null;
}
