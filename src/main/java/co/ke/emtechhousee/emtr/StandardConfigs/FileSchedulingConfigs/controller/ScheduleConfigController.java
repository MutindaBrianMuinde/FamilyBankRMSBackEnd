package co.ke.emtechhousee.emtr.StandardConfigs.FileSchedulingConfigs.controller;

import co.ke.emtechhousee.emtr.StandardConfigs.FileSchedulingConfigs.dtos.ScheduleConfigDto;
import co.ke.emtechhousee.emtr.StandardConfigs.FileSchedulingConfigs.models.ScheduleConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.FileSchedulingConfigs.repositories.ScheduleConfigRepository;
import co.ke.emtechhousee.emtr.StandardConfigs.FileSchedulingConfigs.service.ScheduleConfigService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/file-pull-schedules")
@RequiredArgsConstructor
@Slf4j
@CrossOrigin
public class ScheduleConfigController {
    private final ScheduleConfigService scheduleConfigService;
    private final ScheduleConfigRepository scheduleConfigRepository;

    @PostMapping("/create")
    public ResponseEntity<?> create(@Valid @RequestBody ScheduleConfigDto scheduleConfigDto) {
        scheduleConfigService.create(scheduleConfigDto);
        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(new resp("Scheduler created successfully", HttpStatus.CREATED.value()));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ScheduleConfig> getById(@PathVariable Long id) {
        return ResponseEntity.ok(scheduleConfigService.findById(id));
    }

    @GetMapping("/search")
    public ResponseEntity<Page<ScheduleConfig>> search(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Boolean enabled,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) String sortBy,
            @RequestParam(required = false) String direction) {

        Pageable pageable = buildPageable(page, size, sortBy, direction);
        Page<ScheduleConfig> result = scheduleConfigService.search(q, enabled, pageable);
        return ResponseEntity.ok(result);
    }

    @DeleteMapping("/softDelete/{id}")
    public ResponseEntity<?> softDelete(@PathVariable Long id) {
        Map<String, String> response = scheduleConfigService.delete(id);
        return ResponseEntity.ok(response);
    }

    @PatchMapping("/enable/{id}")
    public ResponseEntity<ScheduleConfig> enableScheduler(@PathVariable Long id) {
        return ResponseEntity.ok(scheduleConfigService.setEnabled(id, true));
    }

    @GetMapping("/getAll")
    public ResponseEntity<Page<ScheduleConfig>> getAll(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) String sortBy,
            @RequestParam(required = false) String direction
    )
        {
        Pageable pageable = buildPageable(page, size, sortBy, direction);
        Page<ScheduleConfig> result = scheduleConfigRepository.findAll(pageable);
        return ResponseEntity.ok(result);
        }

    @GetMapping("/getByHandler")
    public ResponseEntity<Page<ScheduleConfig>> findByHandlerKey(
            @RequestParam String handler,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) String sortBy,
            @RequestParam(required = false) String direction) {

        Pageable pageable = buildPageable(page, size, sortBy, direction);
        Page<ScheduleConfig> result = scheduleConfigService.search(handler, null, pageable);
        return ResponseEntity.ok(result);
    }

    public record resp(String message, Integer statusCode) {
    }



    private Pageable buildPageable(int page, int size, String sortBy, String direction) {
        Sort sort = Sort.unsorted();
        if (sortBy != null && !sortBy.isBlank()) {
            Sort.Direction dir = (direction != null && direction.equalsIgnoreCase("desc"))
                    ? Sort.Direction.DESC : Sort.Direction.ASC;
            sort = Sort.by(dir, sortBy);
        }
        return PageRequest.of(page, size, sort);
    }
}
