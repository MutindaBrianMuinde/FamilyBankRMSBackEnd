package co.ke.emtechhousee.emtr.Dashboard.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor

public class DashboardKpiDto {
    private long totalTransactions;
    private long matched;
    private long exceptions;
    private long reversals;
}
