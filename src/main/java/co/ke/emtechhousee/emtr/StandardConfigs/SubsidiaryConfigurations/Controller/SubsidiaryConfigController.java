package co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Controller;

import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.DTOs.SubsidiaryRequestDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Models.Subsidiary;
import co.ke.emtechhousee.emtr.StandardConfigs.SubsidiaryConfigurations.Service.SubsidiaryConfigService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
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
    public ResponseEntity<Page<Subsidiary>> searchSubsidiaries(
            @RequestParam String searchValue,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        Page<Subsidiary> results = subsidiaryConfigService.search(searchValue, page, size);
        return ResponseEntity.ok(results);
    }




    @GetMapping("/getAll")
    public ResponseEntity<Page<Subsidiary>> findAll(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "id") String sortField,
            @RequestParam(defaultValue = "asc") String sortDirection
    ) {
        Page<Subsidiary> result = subsidiaryConfigService.findAll(page, size, sortField, sortDirection);
        return ResponseEntity.ok(result);
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> getById(@PathVariable Long id) {
        return ResponseEntity.ok(subsidiaryConfigService.findById(id));
    }


    public record resp(String message, Integer statusCode) {
    }


}
