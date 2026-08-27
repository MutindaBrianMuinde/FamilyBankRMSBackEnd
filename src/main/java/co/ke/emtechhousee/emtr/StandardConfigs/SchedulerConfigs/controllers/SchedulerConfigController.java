package co.ke.emtechhousee.emtr.StandardConfigs.SchedulerConfigs.controllers;

import co.ke.emtechhousee.emtr.StandardConfigs.SchedulerConfigs.dto.SchedulerConfigDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.SchedulerConfigs.services.SchedulerConfigService;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ApiResponse;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ResponseBuilder;
import co.ke.emtechhousee.emtr.Utils.apiresponse.PagedResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import lombok.RequiredArgsConstructor;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/scheduler-configs")
@RequiredArgsConstructor
public class SchedulerConfigController {

    private final SchedulerConfigService schedulerConfigService;

    @PostMapping
    public ResponseEntity<SchedulerConfigDTO> create(@RequestBody SchedulerConfigDTO dto) {
        return ResponseEntity.ok(schedulerConfigService.createSchedulerConfig(dto));
    }

    @GetMapping("/{id}")
    public ResponseEntity<SchedulerConfigDTO> getById(@PathVariable Long id) {

        return ResponseEntity.ok(schedulerConfigService.getSchedulerConfigById(id));
    }

    @GetMapping
    public ResponseEntity<ApiResponse<PagedResponse<SchedulerConfigDTO>>> getAll(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "id") String sortBy,
            @RequestParam(defaultValue = "asc") String direction) {

        Sort sort = direction.equalsIgnoreCase("desc")
                ? Sort.by(sortBy).descending()
                : Sort.by(sortBy).ascending();

        Pageable pageable = PageRequest.of(page, size, sort);

        Page<SchedulerConfigDTO> pagedResult =
                schedulerConfigService.getAllSchedulerConfigs(pageable);

        String message = pagedResult.getContent().isEmpty()
                ? "No scheduler configs found."
                : "Scheduler configs records fetched successfully.";

        ApiResponse<PagedResponse<SchedulerConfigDTO>> response =
                ResponseBuilder.paged(
                        pagedResult.getContent(),
                        pagedResult.getNumber(),
                        pagedResult.getTotalElements(),
                        pagedResult.getTotalPages(),
                        message
                );

        return ResponseEntity.ok(response);
    }

    @GetMapping("/search")
    public ResponseEntity<ApiResponse<PagedResponse<SchedulerConfigDTO>>> search(
            @RequestParam String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "id") String sortBy,
            @RequestParam(defaultValue = "asc") String direction) {

        Sort sort = direction.equalsIgnoreCase("desc")
                ? Sort.by(sortBy).descending()
                : Sort.by(sortBy).ascending();

        Pageable pageable = PageRequest.of(page, size, sort);

        Page<SchedulerConfigDTO> pagedResult =
                schedulerConfigService.searchSchedulerConfigs(
                        search,
                        pageable
                );

        String message = pagedResult.getContent().isEmpty()
                ? "No scheduler configs found for search: " + search
                : "Scheduler config search completed successfully.";

        ApiResponse<PagedResponse<SchedulerConfigDTO>> response =
                ResponseBuilder.paged(
                        pagedResult.getContent(),
                        pagedResult.getNumber(),
                        pagedResult.getTotalElements(),
                        pagedResult.getTotalPages(),
                        message
                );

        return ResponseEntity.ok(response);
    }

    @GetMapping("/source/{sourceId}")
    public ResponseEntity<ApiResponse<PagedResponse<SchedulerConfigDTO>>> getBySourceId(
            @PathVariable Long sourceId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "id") String sortBy,
            @RequestParam(defaultValue = "asc") String direction) {

        Sort sort = direction.equalsIgnoreCase("desc")
                ? Sort.by(sortBy).descending()
                : Sort.by(sortBy).ascending();

        Pageable pageable = PageRequest.of(page, size, sort);

        Page<SchedulerConfigDTO> pagedResult =
                schedulerConfigService.getSchedulerConfigsBySourceId(
                        sourceId,
                        pageable
                );

        String message = pagedResult.getContent().isEmpty()
                ? "No scheduler configs found for source location."
                : "Scheduler configs fetched successfully.";

        ApiResponse<PagedResponse<SchedulerConfigDTO>> response =
                ResponseBuilder.paged(
                        pagedResult.getContent(),
                        pagedResult.getNumber(),
                        pagedResult.getTotalElements(),
                        pagedResult.getTotalPages(),
                        message
                );

        return ResponseEntity.ok(response);
    }


    @GetMapping("/source/{sourceId}/search")
    public ResponseEntity<ApiResponse<PagedResponse<SchedulerConfigDTO>>> searchBySource(
            @PathVariable Long sourceId,
            @RequestParam String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "id") String sortBy,
            @RequestParam(defaultValue = "asc") String direction) {

        Sort sort = direction.equalsIgnoreCase("desc")
                ? Sort.by(sortBy).descending()
                : Sort.by(sortBy).ascending();

        Pageable pageable = PageRequest.of(page, size, sort);

        Page<SchedulerConfigDTO> pagedResult =
                schedulerConfigService.searchSchedulerConfigsBySourceId(
                        sourceId,
                        search,
                        pageable
                );

        String message = pagedResult.getContent().isEmpty()
                ? "No scheduler configs found for search: " + search
                : "Scheduler config search completed successfully.";

        ApiResponse<PagedResponse<SchedulerConfigDTO>> response =
                ResponseBuilder.paged(
                        pagedResult.getContent(),
                        pagedResult.getNumber(),
                        pagedResult.getTotalElements(),
                        pagedResult.getTotalPages(),
                        message
                );

        return ResponseEntity.ok(response);
    }

    @PutMapping("/{id}")
    public ResponseEntity<SchedulerConfigDTO> update(
            @PathVariable Long id,
            @RequestBody SchedulerConfigDTO dto) {

        return ResponseEntity.ok(
                schedulerConfigService.updateSchedulerConfig(id, dto)
        );
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {

        schedulerConfigService.deleteSchedulerConfig(id);

        return ResponseEntity.noContent().build();
    }
}