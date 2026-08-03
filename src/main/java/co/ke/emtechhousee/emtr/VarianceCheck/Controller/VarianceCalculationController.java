package co.ke.emtechhousee.emtr.VarianceCheck.Controller;

import co.ke.emtechhousee.emtr.Utils.EntityResponse;
import co.ke.emtechhousee.emtr.VarianceCheck.DTO.VarianceCalculationDTO;
import co.ke.emtechhousee.emtr.VarianceCheck.Service.VarianceCalculationService;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import javax.annotation.processing.FilerException;
import java.io.FileNotFoundException;
import java.text.ParseException;
import java.util.List;
import java.util.Map;

@RestController
@Slf4j
@RequiredArgsConstructor
@RequestMapping(path = "/api/v1/variance-calculation")
@Validated
public class VarianceCalculationController {
    private final VarianceCalculationService varianceCalculationService;

    @PostMapping
    public ResponseEntity<EntityResponse<List<VarianceCalculationDTO>>> computeVariance(
            @RequestParam(name = "moduleTypeId") @NotNull Long moduleTypeId,
            @RequestParam(name = "date") @NotBlank @Pattern(regexp = "\\d{4}-\\d{2}-\\d{2}") String date
    ) throws FilerException, ParseException {
        EntityResponse<List<VarianceCalculationDTO>> response = varianceCalculationService.computeVariance(moduleTypeId, date);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/fetch-by-date")
    public ResponseEntity<EntityResponse<Map<String, Object>>> fetchVarianceComputationsByDate(
            @RequestParam(name = "page") @Min(0) Integer page,
            @RequestParam(name = "size") @Min(1) Integer size,
            @RequestParam(name = "moduleTypeId") @NotNull Long moduleTypeId,
            @RequestParam(name = "date") @NotBlank @Pattern(regexp = "\\d{4}-\\d{2}-\\d{2}") String date
    ) {
        Pageable pageable = PageRequest.of(page, size);
        EntityResponse<Map<String, Object>> response = varianceCalculationService.fetchVarianceComputationsByDate(pageable, moduleTypeId, date);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/all")
    public ResponseEntity<EntityResponse<Map<String, Object>>> fetchAllVarianceComputations(
            @RequestParam(name = "page") @Min(0) Integer page,
            @RequestParam(name = "size") @Min(1) Integer size,
            @RequestParam(name = "moduleTypeId") @NotNull Long moduleTypeId
    ) {
        Pageable pageable = PageRequest.of(page, size);
        EntityResponse<Map<String, Object>> response = varianceCalculationService.fetchAllVarianceComputations(pageable, moduleTypeId);
        return ResponseEntity.ok(response);
    }
}
