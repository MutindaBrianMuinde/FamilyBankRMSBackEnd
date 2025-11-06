package co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Controller;

import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.DTO.ModuleRequestDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Services.ModuleConfigService;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Controller.SubsidiaryConfigController;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/module-type")
@RequiredArgsConstructor
@CrossOrigin
public class ModuleTypeController {
    private final ModuleConfigService moduleConfigService;

    @PostMapping("/create")
    public ResponseEntity<?> createModuleType(@Valid @RequestBody ModuleRequestDTO moduleRequestDTO) {
        moduleConfigService.create(moduleRequestDTO);
        return ResponseEntity.
                status(HttpStatus.OK)
                .body(new resp("Module Type created successfully", HttpStatus.OK.value()));
    }

    @PutMapping("/update/{id}")
    public ResponseEntity<?> updateModuleType(@PathVariable Long id, @Valid @RequestBody ModuleRequestDTO moduleRequestDTO) {
        Map<String, String> response = moduleConfigService.update(id, moduleRequestDTO);
        return ResponseEntity.status(HttpStatus.OK).body(response);
    }

    @PutMapping("/soft-delete/{id}")
    public ResponseEntity<?> softDeleteModuleType(@PathVariable Long id) {
        Map<String, String> response = moduleConfigService.softDelete(id);
        return ResponseEntity.status(HttpStatus.OK).body(response);
    }

    @GetMapping("/getAll")
    public ResponseEntity<Page<ModuleType>> getAllModules(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "id") String sortField,
            @RequestParam(defaultValue = "asc") String sortDirection
    ) throws ResourceNotFoundException {

        Page<ModuleType> pagedModules = moduleConfigService.findAll(page, size, sortField, sortDirection);
        return ResponseEntity.ok(pagedModules);
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> getModuleType(@PathVariable Long id) {
        return ResponseEntity.status(HttpStatus.OK).body(moduleConfigService.findById(id));
    }

    public record resp(String message, Integer statusCode) {
    }
}
