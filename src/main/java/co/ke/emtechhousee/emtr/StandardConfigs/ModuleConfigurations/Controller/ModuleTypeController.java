package co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Controller;

import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.DTO.*;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Services.ModuleConfigService;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.enums.ReconType;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ApiResponse;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ResponseBuilder;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/module-type")
@RequiredArgsConstructor
@CrossOrigin
public class ModuleTypeController {
    private final ModuleConfigService moduleConfigService;
    private final ModuleTypeRepo moduleTypeRepo;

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
    public ResponseEntity<ApiResponse<?>> getAllModules(@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "10") int size, @RequestParam(defaultValue = "id") String sortBy, @RequestParam(defaultValue = "ASC") String direction, @RequestParam(required = false) List<Long> policyIds, @RequestParam(required = false) ReconType reconType) {
        Page<ModuleTypeResponseDTO> data = moduleConfigService.findAll(page, size, sortBy, direction,policyIds, reconType);

        String message = data.getContent().isEmpty() ? "No modules found." : "Modules found successfully.";

        // ApiResponse<?> response = ResponseBuilder.paged(data.getContent(), data.getNumber(), data.getTotalElements(), data.getTotalPages(), message);
        ApiResponse<?> response = ResponseBuilder.paged(data);

        return ResponseEntity.ok(response);
    }


    // Reusable across any feature needing "which modules can the current user act on for
    // permission X" (e.g. initiate reconciliation, manual matching) — filtered server-side from
    // the caller's own token, not a client-supplied policyIds list like /getAll accepts.
    @GetMapping("/with-permission")
    public ResponseEntity<ApiResponse<?>> getModulesWithPermission(@RequestParam String permission) {
        List<ModuleNameIdDTO> modules = moduleConfigService.findAllWithPermission(permission);
        String message = modules.isEmpty() ? "No modules found." : "Modules found successfully.";
        return ResponseEntity.ok(ResponseBuilder.success(modules, message));
    }

    @GetMapping("/search")
    public ResponseEntity<?> getBySearch(
            @RequestParam("keyword") String keyword,
            
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) String sortBy,
            @RequestParam(required = false) String direction
    ) {
        String sortField = (sortBy != null && !sortBy.isBlank()) ? sortBy : "id";
        Sort.Direction dir = (direction != null && direction.equalsIgnoreCase("desc"))
                ? Sort.Direction.DESC : Sort.Direction.ASC;
        Sort sort = Sort.by(dir, sortField);

        Pageable pageable = PageRequest.of(page, size, sort);

        Page<ModuleType> modulePage = moduleTypeRepo.findBySearch(keyword, pageable);

        Page<ModuleTypeResponseDTO> dtoPage = modulePage.map(this.moduleConfigService::mapToDto);


        String message = dtoPage.getContent().isEmpty() ? "No modules found." : "Modules found successfully.";
        ApiResponse<?> response = ResponseBuilder.paged(
                dtoPage.getContent(),
                dtoPage.getNumber(),
                dtoPage.getTotalElements(),
                dtoPage.getTotalPages(),
                message
        );

        return ResponseEntity.ok(response);
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> getModuleType(@PathVariable Long id) {
        return ResponseEntity.status(HttpStatus.OK).body(moduleConfigService.findById(id));
    }

    @GetMapping("/getSessionsPergl/{moduleTypeId}")
    public ResponseEntity<List<ModuleSessionResponseDTO>> getSessionsByGl(@PathVariable Long moduleTypeId) {
        return ResponseEntity.ok(moduleConfigService.getSessionsByModuleType(moduleTypeId));
    }


    @GetMapping("/getSessionsPerglId/{glMaintenanceId}")
    public ResponseEntity<List<ModuleSessionResponseDTO>> getSessionsByGlId(@PathVariable Long glMaintenanceId) {
        return ResponseEntity.ok(moduleConfigService.getSessionsByGlMaintenance(glMaintenanceId));
    }

    public record resp(String message, Integer statusCode) {
    }
}
