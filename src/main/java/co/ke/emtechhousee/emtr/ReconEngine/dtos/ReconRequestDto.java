package co.ke.emtechhousee.emtr.ReconEngine.dtos;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Builder
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ReconRequestDto {
    private Long moduleTypeId;
    private String reconDate;
    private Long sessionId;
    private String startDate;
    private String endDate;

    @Builder.Default
    private Boolean proceedOnFileMiss = false;

    @Builder.Default
    private Boolean proceedOnDateMismatch = false;
}