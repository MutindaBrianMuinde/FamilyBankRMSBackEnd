package co.ke.emtechhousee.emtr.ReconEngine.dtos;

import lombok.Data;

@Data
public class ReconRequestDto {
    private Long moduleTypeId;
    private String reconDate;
    private Long sessionId;
}

