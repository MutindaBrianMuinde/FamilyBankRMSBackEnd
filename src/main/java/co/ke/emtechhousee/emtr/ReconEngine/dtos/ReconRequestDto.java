package co.ke.emtechhousee.emtr.ReconEngine.dtos;

import lombok.Builder;
import lombok.Data;
import lombok.experimental.SuperBuilder;

@SuperBuilder
@Data
public class ReconRequestDto {
    private Long moduleTypeId;
    private String reconDate;
    private Long sessionId;

    @Builder.Default
    private Boolean proceedOnFileMiss = false;
}

