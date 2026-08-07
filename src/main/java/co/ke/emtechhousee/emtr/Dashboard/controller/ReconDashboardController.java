package co.ke.emtechhousee.emtr.Dashboard.controller;

import co.ke.emtechhousee.emtr.Dashboard.dto.DashboardResponseDto;
import co.ke.emtechhousee.emtr.Dashboard.service.ReconDashboardService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/dashboard/reconciliation")
@RequiredArgsConstructor
public class ReconDashboardController {

    private final ReconDashboardService service;

    @GetMapping("/overview")
    public DashboardResponseDto getOverview(
            @RequestParam(required = false) Long moduleTypeId,
            @RequestParam(required = false) Long glId,
            @RequestParam(defaultValue = "month") String period
    ) {
        return service.getDashboardOverview(moduleTypeId, glId, period);
    }
}