package co.ke.emtechhousee.emtr.Utils.Analytics;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class StatusSummaryDTO {

    private String status;
    private long count;
    private BigDecimal amount;
    private String percentage;

}