package co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.dto;

import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.dto.FileConfigDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.services.FileConfigService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import javax.validation.Valid;
import java.util.List;

@RestController
@RequestMapping("/api/v1/file-configs")
@RequiredArgsConstructor
public class FileConfigController {
    
    private final FileConfigService fileConfigService;
    
    @PostMapping
    public ResponseEntity<FileConfigDTO> create(@Valid @RequestBody FileConfigDTO dto) {
        FileConfigDTO created = fileConfigService.create(dto);
        return new ResponseEntity<>(created, HttpStatus.CREATED);
    }
    
    @GetMapping("/{id}")
    public ResponseEntity<FileConfigDTO> getById(@PathVariable Long id) {
        FileConfigDTO dto = fileConfigService.getById(id);
        return ResponseEntity.ok(dto);
    }
    
    @GetMapping
    public ResponseEntity<List<FileConfigDTO>> getAll() {
        List<FileConfigDTO> dtos = fileConfigService.getAll();
        return ResponseEntity.ok(dtos);
    }
    
    @GetMapping("/gl-maintenance/{glMaintenanceId}")
    public ResponseEntity<List<FileConfigDTO>> getByGlMaintenanceId(@PathVariable Long glMaintenanceId) {
        List<FileConfigDTO> dtos = fileConfigService.getByGlMaintenanceId(glMaintenanceId);
        return ResponseEntity.ok(dtos);
    }
    
    @PutMapping("/{id}")
    public ResponseEntity<FileConfigDTO> update(@PathVariable Long id, @Valid @RequestBody FileConfigDTO dto) {
        FileConfigDTO updated = fileConfigService.update(id, dto);
        return ResponseEntity.ok(updated);
    }
    
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        fileConfigService.delete(id);
        return ResponseEntity.noContent().build();
    }
}