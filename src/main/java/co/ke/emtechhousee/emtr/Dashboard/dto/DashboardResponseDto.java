package co.ke.emtechhousee.emtr.Dashboard.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class DashboardResponseDto {
    private DashboardKpiDto kpis;
    private DashboardTrendDto trends;
}