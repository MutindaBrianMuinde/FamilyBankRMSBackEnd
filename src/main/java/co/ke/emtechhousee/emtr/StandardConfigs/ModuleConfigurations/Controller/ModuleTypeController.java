package co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Controller;

import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.DTO.ModuleRequestDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Services.ModuleConfigService;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Controller.SubsidiaryConfigController;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ApiResponse;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ResponseBuilder;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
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
    public ResponseEntity<?> getAllModules(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) String sortBy,
            @RequestParam(required = false) String direction
    ) throws ResourceNotFoundException {
        Sort sort = direction.equalsIgnoreCase("desc") ? Sort.by(sortBy).descending() : Sort.by(sortBy).ascending();
        Pageable pageable = PageRequest.of(page, size, sort);
        Page<ModuleType> data = moduleTypeRepo.findAll(pageable);

        String message =  data.getContent().isEmpty() ? "No modules found." : "modules found successfully.";
        ApiResponse<?> response = ResponseBuilder.paged(data.getContent(), data.getNumber(), data.getTotalElements(), data.getTotalPages(), message);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/search")
    public ResponseEntity<?> getBySearch(
            @RequestParam("keyword") String keyword,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) String sortBy,
            @RequestParam(required = false) String direction
    ) {
        Sort sort = direction.equalsIgnoreCase("desc") ? Sort.by(sortBy).descending() : Sort.by(sortBy).ascending();
        Pageable pageable = PageRequest.of(page, size, sort);
        Page<ModuleType> moduleTypes = moduleTypeRepo.findBySearch(keyword, pageable);

        String message = moduleTypes.getContent().isEmpty() ? "No modules found." : "modules found successfully.";
        ApiResponse<?> response = ResponseBuilder.paged(moduleTypes.getContent(), moduleTypes.getNumber(), moduleTypes.getTotalElements(), moduleTypes.getTotalPages(), message);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> getModuleType(@PathVariable Long id) {
        return ResponseEntity.status(HttpStatus.OK).body(moduleConfigService.findById(id));
    }

    public record resp(String message, Integer statusCode) {
    }
}
