package co.ke.emtechhousee.emtr.Dashboard.service;

import co.ke.emtechhousee.emtr.Dashboard.dto.DashboardResponseDto;

public interface ReconDashboardService {
    DashboardResponseDto getDashboardOverview(Long moduleTypeId, Long glId, String period);
}