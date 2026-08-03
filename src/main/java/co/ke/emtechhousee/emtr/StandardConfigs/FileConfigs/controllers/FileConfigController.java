package co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.controllers;

import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.dto.FileConfigDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.models.FileConfig;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.services.FileConfigService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import javax.validation.Valid;
import java.util.List;

import co.ke.emtechhousee.emtr.Utils.apiresponse.ApiResponse;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ResponseBuilder;
import co.ke.emtechhousee.emtr.Utils.apiresponse.PagedResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;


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
    public ResponseEntity<ApiResponse<PagedResponse<FileConfigDTO>>> getAllFileConfigs(@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "10") int size, @RequestParam(defaultValue = "id") String sortBy, 
        @RequestParam(defaultValue = "asc") String direction) {
        
        Sort sort = direction.equalsIgnoreCase("desc") ? Sort.by(sortBy).descending() : Sort.by(sortBy).ascending();
        
        Pageable pageable = PageRequest.of(page, size, sort);
        Page<FileConfigDTO> pagedResult = fileConfigService.getAllFileConfigs(pageable);
        
        String message = pagedResult.getContent().isEmpty() ? "No file configs found." : "File configs records fetched successfully.";
        
        ApiResponse<PagedResponse<FileConfigDTO>> response = ResponseBuilder.paged(pagedResult.getContent(), pagedResult.getNumber(), pagedResult.getTotalElements(), pagedResult.getTotalPages(), message);
        
        return ResponseEntity.ok(response);
    }

    @GetMapping("/search")
    public ResponseEntity<ApiResponse<PagedResponse<FileConfigDTO>>> searchFileConfigs(@RequestParam String searchValue, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "10") int size, @RequestParam(defaultValue = "id") String sortBy, 
        @RequestParam(defaultValue = "asc") String direction) {
        Sort sort = direction.equalsIgnoreCase("desc") ? Sort.by(sortBy).descending() : Sort.by(sortBy).ascending();

        Pageable pageable = PageRequest.of(page, size, sort);

        Page<FileConfigDTO> pagedResult = fileConfigService.search(searchValue, pageable);
        String message = pagedResult.getContent().isEmpty() ? "No file configs found." : "File configs searched found";

        ApiResponse<PagedResponse<FileConfigDTO>> response = ResponseBuilder.paged(pagedResult.getContent(), pagedResult.getNumber(), pagedResult.getTotalElements(), pagedResult.getTotalPages(), message);

        return ResponseEntity.ok(response);
    }
    
    @GetMapping("/gl-maintenance/{glMaintenanceId}")
    public ResponseEntity<List<FileConfigDTO>> getByGlMaintenanceId(@PathVariable Long glMaintenanceId) {
        List<FileConfigDTO> dtos = fileConfigService.getByGlMaintenanceId(glMaintenanceId);
        return ResponseEntity.ok(dtos);
    }

    @GetMapping("/module-type/{moduleTypeId}")
    public ResponseEntity<List<FileConfigDTO>> getByModuleTypeId(@PathVariable Long moduleTypeId) {
        List<FileConfigDTO> dtos = fileConfigService.getByModuleTypeId(moduleTypeId);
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
