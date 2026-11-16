package co.ke.emtechhousee.emtr.ai.visualize.dashboard.controller;

import co.ke.emtechhousee.emtr.Utils.apiresponse.ApiResponse;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ResponseBuilder;
import co.ke.emtechhousee.emtr.ai.visualize.dashboard.dto.SavedDashboardDtos.FavouriteRequest;
import co.ke.emtechhousee.emtr.ai.visualize.dashboard.dto.SavedDashboardDtos.SaveDashboardRequest;
import co.ke.emtechhousee.emtr.ai.visualize.dashboard.dto.SavedDashboardDtos.SavedDashboardDto;
import co.ke.emtechhousee.emtr.ai.visualize.dashboard.dto.SavedDashboardDtos.SavedDashboardListResponse;
import co.ke.emtechhousee.emtr.ai.visualize.dashboard.dto.SavedDashboardDtos.UpdateDashboardRequest;
import co.ke.emtechhousee.emtr.ai.visualize.dashboard.service.SavedDashboardService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * CRUD API for per-user saved AI dashboards.
 *
 * <p>Base path {@code /api/v1/ai/dashboards}. Gated by the {@code MANAGE_AI_DASHBOARDS} config policy in
 * {@code GeneralHttpFilters}. Responses use the standard {@code ApiResponse} envelope.
 */
@RestController
@RequestMapping("/api/v1/ai/dashboards")
@RequiredArgsConstructor
@Slf4j
public class SavedDashboardController {

    private final SavedDashboardService service;

    @GetMapping
    public ResponseEntity<ApiResponse<SavedDashboardListResponse>> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(ResponseBuilder.success(service.list(page, size), "Dashboards loaded"));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<SavedDashboardDto>> get(@PathVariable UUID id) {
        return ResponseEntity.ok(ResponseBuilder.success(service.get(id), "Dashboard loaded"));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<SavedDashboardDto>> create(@RequestBody SaveDashboardRequest request) {
        return ResponseEntity.ok(ResponseBuilder.success(service.create(request), "Dashboard saved"));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<SavedDashboardDto>> update(
            @PathVariable UUID id, @RequestBody UpdateDashboardRequest request) {
        return ResponseEntity.ok(ResponseBuilder.success(service.update(id, request), "Dashboard updated"));
    }

    @PutMapping("/{id}/favourite")
    public ResponseEntity<ApiResponse<SavedDashboardDto>> setFavourite(
            @PathVariable UUID id, @RequestBody FavouriteRequest request) {
        boolean favourite = request != null && request.isFavourite();
        return ResponseEntity.ok(ResponseBuilder.success(
                service.setFavourite(id, favourite),
                favourite ? "Added to favourites" : "Removed from favourites"));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<ApiResponse<?>> delete(@PathVariable UUID id) {
        service.delete(id);
        return ResponseEntity.ok(ResponseBuilder.success(null, "Dashboard deleted"));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiResponse<?>> handleBadRequest(IllegalArgumentException e) {
        log.warn("Saved dashboard request failed: {}", e.getMessage());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(ResponseBuilder.failure(e.getMessage(), HttpStatus.BAD_REQUEST));
    }
}
