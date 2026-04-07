//package co.ke.emtechhousee.emtr.Dashboard.mapper;
//
//import co.ke.emtechhousee.emtr.Dashboard.dto.DashboardKpiDto;
//import co.ke.emtechhousee.emtr.Dashboard.dto.DashboardTrendDto;
//import co.ke.emtechhousee.emtr.Dashboard.repository.Projection.KpiProjection;
//import co.ke.emtechhousee.emtr.Dashboard.repository.Projection.TrendProjection;
//import org.springframework.stereotype.Component;
//
//import java.util.*;
//
//@Component
//public class ReconDashboardMapper {
//
//    public DashboardTrendDto mapTrends(List<TrendProjection> projections, int periodCount) {
//        List<String> labels = new ArrayList<>();
//        List<DashboardTrendDto.TrendDataset> datasets = new ArrayList<>();
//        Map<String, Map<Integer, Long>> grouped = new HashMap<>();
//
//        for (TrendProjection t : projections) {
//            grouped.computeIfAbsent(t.getModuleLabel(), k -> new HashMap<>())
//                    .put(t.getPeriod(), t.getCount());
//        }
//
//        for (int i = 1; i <= periodCount; i++) labels.add(String.valueOf(i));
//
//        for (var entry : grouped.entrySet()) {
//            List<Long> data = new ArrayList<>();
//            for (int i = 1; i <= periodCount; i++) data.add(entry.getValue().getOrDefault(i, 0L));
//            datasets.add(new DashboardTrendDto.TrendDataset(entry.getKey(), data));
//        }
//
//        return new DashboardTrendDto(labels, datasets);
//    }
//
//    public DashboardKpiDto mapKpis(KpiProjection projection) {
//        if (projection == null) return new DashboardKpiDto(0L, 0L, 0L, 0L);
//        return new DashboardKpiDto(
//                projection.getTotalTransactions(),
//                projection.getMatched(),
//                projection.getExceptions(),
//                projection.getReversals()
//        );
//    }
//}

package co.ke.emtechhousee.emtr.Dashboard.mapper;

import co.ke.emtechhousee.emtr.Dashboard.dto.DashboardKpiDto;
import co.ke.emtechhousee.emtr.Dashboard.dto.DashboardTrendDto;
import co.ke.emtechhousee.emtr.Dashboard.repository.Projection.KpiProjection;
import co.ke.emtechhousee.emtr.Dashboard.repository.Projection.TrendProjection;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

@Component
public class ReconDashboardMapper {

    /**
     * Maps TrendProjection list into DashboardTrendDto with simple labels and counts.
     *
     * @param projections List of TrendProjection
     * @param periodCount Total number of periods (e.g., 7 days, 12 months)
     * @return DashboardTrendDto
     */
    public DashboardTrendDto mapTrends(List<TrendProjection> projections, int periodCount) {
        List<String> labels = new ArrayList<>();
        List<Long> counts = new ArrayList<>();

        // Fill labels as "1", "2", ..., periodCount
        for (int i = 1; i <= periodCount; i++) labels.add(String.valueOf(i));

        // Initialize counts to 0
        for (int i = 0; i < periodCount; i++) counts.add(0L);

        // Aggregate counts per period (period is assumed to be 1-based)
        for (TrendProjection t : projections) {
            int index = t.getPeriod() - 1;
            if (index >= 0 && index < periodCount) {
                counts.set(index, counts.get(index) + t.getCount());
            }
        }

        return new DashboardTrendDto(labels, counts);
    }

    /**
     * Maps KpiProjection into DashboardKpiDto
     *
     * @param projection KpiProjection from repository
     * @return DashboardKpiDto
     */
    public DashboardKpiDto mapKpis(KpiProjection projection) {
        if (projection == null) return new DashboardKpiDto(0L, 0L, 0L, 0L);

        return new DashboardKpiDto(
                projection.getTotalTransactions(),
                projection.getMatched(),
                projection.getExceptions(),
                projection.getReversals()
        );
    }
}