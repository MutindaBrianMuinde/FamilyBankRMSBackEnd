package co.ke.emtechhousee.emtr.Dashboard.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class DashboardTrendDto {
    private List<String> labels;
    private List<Long> counts;
}