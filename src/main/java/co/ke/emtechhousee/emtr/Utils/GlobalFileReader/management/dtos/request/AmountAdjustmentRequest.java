package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AmountAdjustmentRequest {
    private Long id;
    private Integer columnIndex;
    private String operation; // ADD or SUBTRACT
    private String label;
    private Boolean enabled;
    private Integer priority;
}
