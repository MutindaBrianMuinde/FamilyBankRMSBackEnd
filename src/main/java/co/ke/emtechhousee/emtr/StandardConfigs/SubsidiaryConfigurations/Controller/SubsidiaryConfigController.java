package co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Controller;

import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.DTOs.SubsidiaryRequestDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Models.Subsidiary;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Repository.SubsidiaryConfigRepo;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Service.SubsidiaryConfigService;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ApiResponse;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ResponseBuilder;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import javax.validation.Valid;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/subsidiary-config")
@RequiredArgsConstructor
@CrossOrigin
public class SubsidiaryConfigController {
    private final SubsidiaryConfigService subsidiaryConfigService;
    private final SubsidiaryConfigRepo subsidiaryConfigRepo;

    @PostMapping("/create")
    public ResponseEntity<?> create(@Valid @RequestBody SubsidiaryRequestDTO subsidiaryRequestDTO) {
        subsidiaryConfigService.create(subsidiaryRequestDTO);
        return ResponseEntity
                .status(200)
                .body(new resp("Subsidiary created successfully", 200));
    }

    @PutMapping("/update/{id}")
    public ResponseEntity<?> update(@PathVariable Long id,
                                    @Valid @RequestBody SubsidiaryRequestDTO dto) {
        Map<String, String> response = subsidiaryConfigService.update(id, dto);
        return ResponseEntity.ok(response);
    }

    @DeleteMapping("/soft-delete/{id}")
    public ResponseEntity<?> softDelete(@PathVariable Long id) {
        Map<String, String> response = subsidiaryConfigService.softDelete(id);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/search")
    public ResponseEntity<?> searchSubsidiaries(
            @RequestParam String searchValue,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) String sortBy,
            @RequestParam(required = false)  String direction) {
        Sort sort = direction.equalsIgnoreCase("desc") ? Sort.by(sortBy).descending() : Sort.by(sortBy).ascending();
        Pageable pageable = PageRequest.of(page, size, sort);
        Page<Subsidiary> results = subsidiaryConfigRepo.searchSubsidiaries(searchValue, pageable);
        String message = results.getContent().isEmpty() ? "No subsidiaries found with key word" : "Subsidiary searched fetched.";
        ApiResponse<?> response = ResponseBuilder.paged(results.getContent(), results.getNumber(), results.getTotalElements(), results.getTotalPages(), message);
        return ResponseEntity.ok(response);
    }




    @GetMapping("/getAll")
    public ResponseEntity<?> findAll(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "id") String sortBy,
            @RequestParam(defaultValue = "asc") String direction
    ) {
        Sort sort = direction.equalsIgnoreCase("desc") ? Sort.by(sortBy).descending() : Sort.by(sortBy).ascending();
        Pageable pageable = PageRequest.of(page, size, sort);
        Page<Subsidiary> data = subsidiaryConfigRepo.findAll(pageable);
        String feedback = data.getContent().isEmpty() ? "No subsidiaries found." : "Subsidiaries fetched successfully.";
        ApiResponse<?> response = ResponseBuilder.paged(data.getContent(), data.getNumber(), data.getTotalElements(), data.getTotalPages(), feedback);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> getById(@PathVariable Long id) {
        return ResponseEntity.ok(subsidiaryConfigService.findById(id));
    }


    public record resp(String message, Integer statusCode) {
    }


}
