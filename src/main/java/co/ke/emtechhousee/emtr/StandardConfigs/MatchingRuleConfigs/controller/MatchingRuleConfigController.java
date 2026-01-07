package co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.controller;

import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.dto.MatchingRuleConfigRequestDto;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.dto.MatchingRuleConfigResponseDto;
import co.ke.emtechhousee.emtr.StandardConfigs.MatchingRuleConfigs.services.MatchingRuleConfigService;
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
@RequestMapping("/api/v1/matching-rule-configs")
@RequiredArgsConstructor
public class MatchingRuleConfigController {
    
    private final MatchingRuleConfigService service;
    
    // @PostMapping
    // public ResponseEntity<MatchingRuleConfigResponseDto> create(@Valid @RequestBody MatchingRuleConfigRequestDto dto) {
    //     MatchingRuleConfigResponseDto created = service.create(dto);
    //     return new ResponseEntity<>(created, HttpStatus.CREATED);
    // }
    
    @GetMapping("/{id}")
    public ResponseEntity<MatchingRuleConfigResponseDto> getById(@PathVariable Long id) {
        MatchingRuleConfigResponseDto dto = service.getById(id);
        return ResponseEntity.ok(dto);
    }
    
    @GetMapping
    public ResponseEntity<ApiResponse<PagedResponse<MatchingRuleConfigResponseDto>>> getAllMatchingRuleConfigs(@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "10") int size, @RequestParam(defaultValue = "id") String sortBy, @RequestParam(defaultValue = "asc") String direction) {
        
        Sort sort = direction.equalsIgnoreCase("desc") ? Sort.by(sortBy).descending() : Sort.by(sortBy).ascending();
        
        Pageable pageable = PageRequest.of(page, size, sort);
        Page<MatchingRuleConfigResponseDto> pagedResult = service.getAllMatchingRuleConfigs(pageable);
        
        String message = pagedResult.getContent().isEmpty() ? "No matching rule configs found." : "Matching rule configs records fetched successfully.";
        
        ApiResponse<PagedResponse<MatchingRuleConfigResponseDto>> response = ResponseBuilder.paged(pagedResult.getContent(), pagedResult.getNumber(), pagedResult.getTotalElements(), pagedResult.getTotalPages(), message);
        
        return ResponseEntity.ok(response);
    }
    
    @GetMapping("/search")
    public ResponseEntity<ApiResponse<PagedResponse<MatchingRuleConfigResponseDto>>> searchMatchingRuleConfigs(@RequestParam String searchValue, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "10") int size, @RequestParam(defaultValue = "id") String sortBy, @RequestParam(defaultValue = "asc") String direction) {
        
        Sort sort = direction.equalsIgnoreCase("desc") ? Sort.by(sortBy).descending() : Sort.by(sortBy).ascending();
        
        Pageable pageable = PageRequest.of(page, size, sort);
        Page<MatchingRuleConfigResponseDto> pagedResult = service.search(searchValue, pageable);
        
        String message = pagedResult.getContent().isEmpty() ? "No matching rule configs found." : "Matching rule configs searched found";
        
        ApiResponse<PagedResponse<MatchingRuleConfigResponseDto>> response = ResponseBuilder.paged(pagedResult.getContent(), pagedResult.getNumber(), pagedResult.getTotalElements(), pagedResult.getTotalPages(), message);
        
        return ResponseEntity.ok(response);
    }
    
    @GetMapping("/status/{status}")
    public ResponseEntity<List<MatchingRuleConfigResponseDto>> getByStatus(@PathVariable Boolean status) {
        List<MatchingRuleConfigResponseDto> dtos = service.getByStatus(status);
        return ResponseEntity.ok(dtos);
    }
    
    @GetMapping("/matching-config/{matchingConfigId}")
    public ResponseEntity<List<MatchingRuleConfigResponseDto>> getByMatchingConfigId(@PathVariable Long matchingConfigId) {
        List<MatchingRuleConfigResponseDto> dtos = service.getByMatchingConfigId(matchingConfigId);
        return ResponseEntity.ok(dtos);
    }
    
    @GetMapping("/matching-config/{matchingConfigId}/ordered")
    public ResponseEntity<List<MatchingRuleConfigResponseDto>> getByMatchingConfigIdOrderedByPriority(@PathVariable Long matchingConfigId) {
        List<MatchingRuleConfigResponseDto> dtos = service.getByMatchingConfigIdOrderedByPriority(matchingConfigId);
        return ResponseEntity.ok(dtos);
    }
    
    // @PutMapping("/{id}")
    // public ResponseEntity<MatchingRuleConfigResponseDto> update(@PathVariable Long id, @Valid @RequestBody MatchingRuleConfigRequestDto dto) {
    //     MatchingRuleConfigResponseDto updated = service.update(id, dto);
    //     return ResponseEntity.ok(updated);
    // }
    
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }
}