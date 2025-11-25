package co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.controller;

import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.dto.MatchingConfigRequestDto;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.dto.MatchingConfigResponseDto;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingConfigs.services.MatchingConfigService;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ApiResponse;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ResponseBuilder;
import co.ke.emtechhousee.emtr.Utils.apiresponse.PagedResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import javax.validation.Valid;
import java.util.List;

@RestController
@RequestMapping("/api/v1/matching-configs")
@RequiredArgsConstructor
public class MatchingConfigController {
    
    private final MatchingConfigService service;
    
    @PostMapping
    public ResponseEntity<MatchingConfigResponseDto> create(@Valid @RequestBody MatchingConfigRequestDto dto) {
        MatchingConfigResponseDto created = service.create(dto);
        return new ResponseEntity<>(created, HttpStatus.CREATED);
    }
    
    @GetMapping("/{id}")
    public ResponseEntity<MatchingConfigResponseDto> getById(@PathVariable Long id) {
        MatchingConfigResponseDto dto = service.getById(id);
        return ResponseEntity.ok(dto);
    }
    
    @GetMapping
    public ResponseEntity<ApiResponse<PagedResponse<MatchingConfigResponseDto>>> getAllMatchingConfigs(@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "10") int size, @RequestParam(defaultValue = "id") String sortBy,
            @RequestParam(defaultValue = "asc") String direction) {
        
        Sort sort = direction.equalsIgnoreCase("desc") ? Sort.by(sortBy).descending() : Sort.by(sortBy).ascending();
        
        Pageable pageable = PageRequest.of(page, size, sort);
        Page<MatchingConfigResponseDto> pagedResult = service.getAllMatchingConfigs(pageable);
        
        String message = pagedResult.getContent().isEmpty() ? "No matching configs found." : "Matching configs records fetched successfully.";
        
        ApiResponse<PagedResponse<MatchingConfigResponseDto>> response = ResponseBuilder.paged(pagedResult.getContent(), pagedResult.getNumber(), pagedResult.getTotalElements(), pagedResult.getTotalPages(), message);
        
        return ResponseEntity.ok(response);
    }
    
    @GetMapping("/search")
    public ResponseEntity<ApiResponse<PagedResponse<MatchingConfigResponseDto>>> searchMatchingConfigs(@RequestParam String searchValue, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "10") int size, @RequestParam(defaultValue = "id") String sortBy, @RequestParam(defaultValue = "asc") String direction) {
        
        Sort sort = direction.equalsIgnoreCase("desc") ? Sort.by(sortBy).descending() : Sort.by(sortBy).ascending();
        
        Pageable pageable = PageRequest.of(page, size, sort);
        Page<MatchingConfigResponseDto> pagedResult = service.search(searchValue, pageable);
        
        String message = pagedResult.getContent().isEmpty() ? "No matching configs found." : "Matching configs searched found";
        
        ApiResponse<PagedResponse<MatchingConfigResponseDto>> response = ResponseBuilder.paged(pagedResult.getContent(), pagedResult.getNumber(), pagedResult.getTotalElements(), pagedResult.getTotalPages(), message);
        
        return ResponseEntity.ok(response);
    }
    
    @GetMapping("/status/{status}")
    public ResponseEntity<List<MatchingConfigResponseDto>> getByStatus(@PathVariable Boolean status) {
        List<MatchingConfigResponseDto> dtos = service.getByStatus(status);
        return ResponseEntity.ok(dtos);
    }
    
    @GetMapping("/gl-maintenance/{glMaintenanceId}")
    public ResponseEntity<List<MatchingConfigResponseDto>> getByGlMaintenanceId(@PathVariable Long glMaintenanceId) {
        List<MatchingConfigResponseDto> dtos = service.getByGlMaintenanceId(glMaintenanceId);
        return ResponseEntity.ok(dtos);
    }
    
    @PutMapping("/{id}")
    public ResponseEntity<MatchingConfigResponseDto> update(@PathVariable Long id, @Valid @RequestBody MatchingConfigRequestDto dto) {
        MatchingConfigResponseDto updated = service.update(id, dto);
        return ResponseEntity.ok(updated);
    }
    
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }
}