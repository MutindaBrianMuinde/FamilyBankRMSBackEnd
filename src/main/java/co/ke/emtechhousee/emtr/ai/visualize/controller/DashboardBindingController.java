package co.ke.emtechhousee.emtr.ai.visualize.controller;

import co.ke.emtechhousee.emtr.ai.visualize.dto.DashboardBindingDtos.ExecuteBindingsRequest;
import co.ke.emtechhousee.emtr.ai.visualize.dto.DashboardBindingDtos.ExecuteBindingsResponse;
import co.ke.emtechhousee.emtr.ai.visualize.service.DashboardBindingService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Executes the data bindings of an AI dashboard so widgets can render live data.
 *
 * <p>Base path {@code /api/v1/ai/dashboard}. Open to any authenticated AI user (the dashboard-creation
 * flow is available to everyone) — no explicit policy, falls through to {@code authenticated()}. The
 * response is returned raw ({@code { results: [...] }}) to match the frontend
 * {@code DashboardRuntimeService}, which reads {@code res.results} directly (no ApiResponse envelope).
 */
@RestController
@RequestMapping("/api/v1/ai/dashboard")
@RequiredArgsConstructor
@Slf4j
public class DashboardBindingController {

    private final DashboardBindingService bindingService;

    @PostMapping("/execute-bindings")
    public ResponseEntity<ExecuteBindingsResponse> executeBindings(
            @RequestBody ExecuteBindingsRequest request,
            HttpServletRequest httpRequest) {
        return ResponseEntity.ok(bindingService.execute(request, httpRequest));
    }
}
