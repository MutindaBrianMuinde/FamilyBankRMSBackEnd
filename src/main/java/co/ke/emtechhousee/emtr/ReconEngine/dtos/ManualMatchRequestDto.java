package co.ke.emtechhousee.emtr.ReconEngine.dtos;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ManualMatchRequestDto {
    private Long glId;
    private List<Long> transactionIds;
    private String reason;
}
