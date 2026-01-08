package co.ke.emtechhousee.emtr.StandardConfigs.SchedulerConfigs.controllers;

import co.ke.emtechhousee.emtr.StandardConfigs.SchedulerConfigs.models.SchedulerConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.SchedulerConfigs.services.SchedulerConfigService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import lombok.RequiredArgsConstructor;


import java.util.List;
import javax.validation.Valid;

@RestController
@RequestMapping("/api/v1/scheduler-configs")
@RequiredArgsConstructor
public class SchedulerConfigController {

    private final SchedulerConfigService schedulerConfigService;

    @PostMapping
    public ResponseEntity<SchedulerConfig> create(@RequestBody SchedulerConfig config) {
        return ResponseEntity.ok(schedulerConfigService.createSchedulerConfig(config));
    }

    @GetMapping("/{id}")
    public ResponseEntity<SchedulerConfig> getById(@PathVariable Long id) {
        return ResponseEntity.ok(schedulerConfigService.getSchedulerConfigById(id));
    }

    @GetMapping
    public ResponseEntity<List<SchedulerConfig>> getAll() {
        return ResponseEntity.ok(schedulerConfigService.getAllSchedulerConfigs());
    }

    @GetMapping("/source/{sourceId}")
    public ResponseEntity<List<SchedulerConfig>> getBySourceId(@PathVariable Long sourceId) {
        return ResponseEntity.ok(schedulerConfigService.getSchedulerConfigsBySourceId(sourceId));
    }

    @PutMapping("/{id}")
    public ResponseEntity<SchedulerConfig> update(@PathVariable Long id, @RequestBody SchedulerConfig config) {
        return ResponseEntity.ok(schedulerConfigService.updateSchedulerConfig(id, config));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        schedulerConfigService.deleteSchedulerConfig(id);
        return ResponseEntity.noContent().build();
    }
}