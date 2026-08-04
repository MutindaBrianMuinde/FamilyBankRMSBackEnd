package co.ke.emtechhousee.emtr.ManualExecution.Enums;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ManualMatchReviewDTO {
    private Long moduleTypeId;
    private List<Long> transactionIds;
    private ManualMatchStatus decision;
    private String comments;
}
