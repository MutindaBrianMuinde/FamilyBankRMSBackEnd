package co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.controller;

import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.dto.GlMaintenanceDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.services.GlMaintenanceService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/gl-maintenance")
@RequiredArgsConstructor
public class GlMaintenanceController {

    private final GlMaintenanceService service;

    @PostMapping
    public ResponseEntity<GlMaintenanceDTO> createGlMaintenance(@Valid @RequestBody GlMaintenanceDTO dto) {
        GlMaintenanceDTO created = service.createGlMaintenance(dto);
        return new ResponseEntity<>(created, HttpStatus.CREATED);
    }

    @PutMapping("/{id}")
    public ResponseEntity<GlMaintenanceDTO> updateGlMaintenance(
            @PathVariable Long id,
            @Valid @RequestBody GlMaintenanceDTO dto) {
        GlMaintenanceDTO updated = service.updateGlMaintenance(id, dto);
        return ResponseEntity.ok(updated);
    }

    @GetMapping("/{id}")
    public ResponseEntity<GlMaintenanceDTO> getGlMaintenanceById(@PathVariable Long id) {
        GlMaintenanceDTO dto = service.getGlMaintenanceById(id);
        return ResponseEntity.ok(dto);
    }

    @GetMapping
    public ResponseEntity<List<GlMaintenanceDTO>> getAllGlMaintenance() {
        List<GlMaintenanceDTO> list = service.getAllGlMaintenance();
        return ResponseEntity.ok(list);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteGlMaintenance(@PathVariable Long id) {
        service.deleteGlMaintenance(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/status/{status}")
    public ResponseEntity<List<GlMaintenanceDTO>> getGlMaintenanceByStatus(@PathVariable Boolean status) {
        List<GlMaintenanceDTO> list = service.getGlMaintenanceByStatus(status);
        return ResponseEntity.ok(list);
    }
}