package co.ke.emtechhousee.emtr.StandardConfigs.SchedulerConfigs.controllers;

import co.ke.emtechhousee.emtr.StandardConfigs.SchedulerConfigs.dto.SchedulerConfigDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.SchedulerConfigs.services.SchedulerConfigService;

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
    public ResponseEntity<SchedulerConfigDTO> create(
            @RequestBody SchedulerConfigDTO dto) {

        return ResponseEntity.ok(
                schedulerConfigService.createSchedulerConfig(dto)
        );
    }

    @GetMapping("/{id}")
    public ResponseEntity<SchedulerConfigDTO> getById(
            @PathVariable Long id) {

        return ResponseEntity.ok(
                schedulerConfigService.getSchedulerConfigById(id)
        );
    }

    @GetMapping
    public ResponseEntity<List<SchedulerConfigDTO>> getAll() {

        return ResponseEntity.ok(
                schedulerConfigService.getAllSchedulerConfigs()
        );
    }

    @GetMapping("/source/{sourceId}")
    public ResponseEntity<List<SchedulerConfigDTO>> getBySourceId(
            @PathVariable Long sourceId) {

        return ResponseEntity.ok(
                schedulerConfigService.getSchedulerConfigsBySourceId(sourceId)
        );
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