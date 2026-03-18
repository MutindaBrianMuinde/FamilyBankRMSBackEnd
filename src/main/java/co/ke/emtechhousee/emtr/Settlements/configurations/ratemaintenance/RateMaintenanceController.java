package co.ke.emtechhousee.emtr.Settlements.configurations.ratemaintenance;

import co.ke.emtechhousee.emtr.Settlements.configurations.ratemaintenance.dto.RateMaintenanceRequest;
import co.ke.emtechhousee.emtr.Settlements.configurations.ratemaintenance.dto.RateMaintenanceResponse;
import co.ke.emtechhousee.emtr.Settlements.configurations.ratemaintenance.enums.RangeType;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ApiResponse;
import co.ke.emtechhousee.emtr.Utils.apiresponse.PagedResponse;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@Slf4j
@RestController
@RequestMapping("/api/v1/settlements/rate-maintenance")
public class RateMaintenanceController {

    private final RateMaintenanceService rateMaintenanceService;

    public RateMaintenanceController(RateMaintenanceService rateMaintenanceService) {
        this.rateMaintenanceService = rateMaintenanceService;
    }

    @PostMapping
    public ResponseEntity<ApiResponse<RateMaintenanceResponse>> createRateMaintenance(
            @Valid @RequestBody RateMaintenanceRequest request) {
        ApiResponse<RateMaintenanceResponse> response = rateMaintenanceService.create(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<RateMaintenanceResponse>> updateRateMaintenance(
            @PathVariable Long id,
            @Valid @RequestBody RateMaintenanceRequest request) {
        ApiResponse<RateMaintenanceResponse> response = rateMaintenanceService.update(id, request);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<RateMaintenanceResponse>> getRateMaintenanceById(@PathVariable Long id) {
        ApiResponse<RateMaintenanceResponse> response = rateMaintenanceService.findById(id);
        return ResponseEntity.ok(response);
    }

    @GetMapping
    public ResponseEntity<ApiResponse<PagedResponse<RateMaintenanceResponse>>> fetchRateMaintenances(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) String sortBy,
            @RequestParam(required = false) String direction,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String searchValue,
            @RequestParam(required = false) Long moduleTypeId,
            @RequestParam(required = false) Long subsidiaryId,
            @RequestParam(required = false) RangeType rangeType) {
        ApiResponse<PagedResponse<RateMaintenanceResponse>> response = rateMaintenanceService.fetchRateMaintenances(
                page, size, sortBy, direction, status, searchValue, moduleTypeId, subsidiaryId, rangeType);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/{id}/verify")
    public ResponseEntity<ApiResponse<RateMaintenanceResponse>> verifyRateMaintenance(@PathVariable Long id) {
        ApiResponse<RateMaintenanceResponse> response = rateMaintenanceService.verify(id);
        return ResponseEntity.ok(response);
    }
}
