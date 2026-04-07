package co.ke.emtechhousee.emtr.Dashboard.service;

import co.ke.emtechhousee.emtr.Dashboard.dto.DashboardResponseDto;
import co.ke.emtechhousee.emtr.Dashboard.dto.DashboardTrendDto;
import co.ke.emtechhousee.emtr.Dashboard.dto.DashboardKpiDto;
import co.ke.emtechhousee.emtr.Dashboard.mapper.ReconDashboardMapper;
import co.ke.emtechhousee.emtr.Dashboard.repository.ReconRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ReconDashboardServiceImpl implements ReconDashboardService {

    private final ReconRepository reconRepository;
    private final ReconDashboardMapper mapper;

    @Override
    public DashboardResponseDto getDashboardOverview(Long moduleTypeId, Long glId, String period) {

        Date endDate = new Date();
        Date startDate;
        int periodCount;

        Calendar cal = new GregorianCalendar();
        cal.setTime(endDate);

        switch (period.toLowerCase()) {
            case "day" -> {
                cal.add(Calendar.DAY_OF_MONTH, -6);
                startDate = cal.getTime();
                periodCount = 7;
            }
            case "month" -> {
                cal.add(Calendar.MONTH, -11);
                cal.set(Calendar.DAY_OF_MONTH, 1);
                startDate = cal.getTime();
                periodCount = 12;
            }
            case "year" -> {
                cal.add(Calendar.YEAR, -4);
                cal.set(Calendar.DAY_OF_YEAR, 1);
                startDate = cal.getTime();
                periodCount = 5;
            }
            default -> throw new IllegalArgumentException("Invalid period: " + period);
        }

        // Fetch KPIs
        var kpiProjection = reconRepository.getKpis(moduleTypeId, glId, startDate, endDate);
        DashboardKpiDto kpiDto = new DashboardKpiDto(
                kpiProjection.getTotalTransactions(),
                kpiProjection.getMatched(),
                kpiProjection.getExceptions(),
                kpiProjection.getReversals()
        );

        // Fetch Trends
        List trendsRaw = reconRepository.getTrends(moduleTypeId, glId, startDate, endDate);
        DashboardTrendDto trendDto = mapper.mapTrends(trendsRaw, periodCount);

        return new DashboardResponseDto(kpiDto, trendDto);
    }
}