package co.ke.emtechhousee.emtr.ReconEngine.dtos;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

@SuperBuilder
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ReconRequestDto {
    private Long moduleTypeId;
    private String reconDate;
    private Long sessionId;

    @Builder.Default
    private Boolean proceedOnFileMiss = false;
}
