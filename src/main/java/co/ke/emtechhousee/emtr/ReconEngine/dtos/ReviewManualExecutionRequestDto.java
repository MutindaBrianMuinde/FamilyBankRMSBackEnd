package co.ke.emtechhousee.emtr.ReconEngine.dtos;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReviewManualExecutionRequestDto {
    private Long requestId;
    private boolean approve; // true = approve, false = reject
    private String reviewComments;

}
