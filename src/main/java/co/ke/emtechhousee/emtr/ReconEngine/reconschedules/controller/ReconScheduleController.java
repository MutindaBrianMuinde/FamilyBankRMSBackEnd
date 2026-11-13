package co.ke.emtechhousee.emtr.ReconEngine.reconschedules.controller;

import co.ke.emtechhousee.emtr.ReconEngine.reconschedules.dtos.ReconScheduleRequest;
import co.ke.emtechhousee.emtr.ReconEngine.reconschedules.dtos.ReconScheduleResponse;
import co.ke.emtechhousee.emtr.ReconEngine.reconschedules.dtos.ScheduleRunResponse;
import co.ke.emtechhousee.emtr.ReconEngine.reconschedules.services.ReconScheduleService;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ApiResponse;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ResponseBuilder;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.Map;

@RestController
@RequestMapping("api/v1/recon/schedules")
@RequiredArgsConstructor
@CrossOrigin
public class ReconScheduleController {

    private final ReconScheduleService scheduleService;

    @PostMapping("/create")
    public ResponseEntity<?> create(@RequestBody ReconScheduleRequest request) {
        return respond(HttpStatus.CREATED, scheduleService.create(request), "Schedule created");
    }

    @PutMapping("/{id}")
    public ResponseEntity<?> update(@PathVariable Long id, @RequestBody ReconScheduleRequest request) {
        return respond(HttpStatus.OK, scheduleService.update(id, request), "Schedule updated");
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> get(@PathVariable Long id) {
        return respond(HttpStatus.OK, scheduleService.get(id), "Schedule retrieved");
    }

    @GetMapping("/all")
    public ResponseEntity<?> list(@RequestParam(required = false) Long moduleTypeId,
                                  @RequestParam(defaultValue = "0") int page,
                                  @RequestParam(defaultValue = "20") int size) {
        Page<ReconScheduleResponse> data = scheduleService.list(moduleTypeId, PageRequest.of(page, size));
        return ResponseEntity.ok(ResponseBuilder.paged(data.getContent(), data.getNumber(), data.getTotalElements(),
                data.getTotalPages(), data.isEmpty() ? "No schedules found." : "Schedules fetched successfully."));
    }

    @PostMapping("/{id}/pause")
    public ResponseEntity<?> pause(@PathVariable Long id) {
        return respond(HttpStatus.OK, scheduleService.pause(id), "Schedule paused");
    }

    @PostMapping("/{id}/resume")
    public ResponseEntity<?> resume(@PathVariable Long id) {
        return respond(HttpStatus.OK, scheduleService.resume(id), "Schedule resumed");
    }

    @PostMapping("/{id}/run-now")
    public ResponseEntity<?> runNow(@PathVariable Long id) {
        return respond(HttpStatus.ACCEPTED, Map.of("runId", scheduleService.runNow(id)), "Run started");
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<?> delete(@PathVariable Long id) {
        scheduleService.delete(id);
        return respond(HttpStatus.OK, null, "Schedule deleted");
    }

    @GetMapping("/{id}/runs")
    public ResponseEntity<?> runs(@PathVariable Long id,
                                  @RequestParam(defaultValue = "0") int page,
                                  @RequestParam(defaultValue = "20") int size) {
        Page<ScheduleRunResponse> data = scheduleService.runs(id, PageRequest.of(page, size));
        return ResponseEntity.ok(ResponseBuilder.paged(data.getContent(), data.getNumber(), data.getTotalElements(),
                data.getTotalPages(), data.isEmpty() ? "No runs found." : "Runs fetched successfully."));
    }

    @PostMapping("/runs/{runId}/retry")
    public ResponseEntity<?> retry(@PathVariable Long runId) {
        return respond(HttpStatus.ACCEPTED, Map.of("runId", scheduleService.retryRun(runId)), "Retry started");
    }

    @ExceptionHandler(OptimisticLockingFailureException.class)
    public ResponseEntity<?> onConflict(OptimisticLockingFailureException e) {
        return respond(HttpStatus.CONFLICT, null, "This schedule was changed by someone else. Reload it and try again.");
    }

    private <T> ResponseEntity<?> respond(HttpStatus status, T data, String message) {
        return ResponseEntity.status(status)
                .body(new ApiResponse<>(true, data, status.value(), message, LocalDateTime.now().toString()));
    }
}