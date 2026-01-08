package co.ke.emtechhousee.emtr.ReconEngine.dtos;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;

import java.util.Date;

@Data
public class ReconRequestDto {
    private Long moduleTypeId;
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd")
    private Date processingDate;
}

