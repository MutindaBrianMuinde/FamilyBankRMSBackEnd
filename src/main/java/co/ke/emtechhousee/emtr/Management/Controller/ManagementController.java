package co.ke.emtechhousee.emtr.Management.Controller;

import co.ke.emtechhousee.emtr.Management.Service.ManagementService;
import co.ke.emtechhousee.emtr.Utils.EntityResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Date;

@Slf4j
@RequiredArgsConstructor
@RestController
@RequestMapping("api/v1/management-reports")
@CrossOrigin
public class ManagementController {

    private final ManagementService managementService;

    @GetMapping("/modules-by-initiation-status")
    public ResponseEntity<?> getModulesByInitiationStatus(
            @RequestParam("reconDate") @DateTimeFormat(pattern = "yyyy-MM-dd") Date reconDate,
            @RequestParam("initiated") boolean initiated
    ) {
        try {
            return ResponseEntity.ok(managementService.getModulesByInitiationStatus(reconDate, initiated));
        } catch (Exception e) {
            log.error("Error fetching modules by initiation status: {}", e.getMessage(), e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(EntityResponse.builder()
                            .message("Error fetching modules by initiation status.")
                            .statusCode(HttpStatus.INTERNAL_SERVER_ERROR.value())
                            .build());
        }
    }

    @GetMapping("/initiation-trend")
    public ResponseEntity<?> getInitiationTrend(
            @RequestParam("reconDate") @DateTimeFormat(pattern = "yyyy-MM-dd") Date reconDate
    ) {
        try {
            return ResponseEntity.ok(managementService.getInitiationTrend(reconDate));
        } catch (Exception e) {
            log.error("Error fetching initiation trend: {}", e.getMessage(), e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(EntityResponse.builder()
                            .message("Error fetching initiation trend.")
                            .statusCode(HttpStatus.INTERNAL_SERVER_ERROR.value())
                            .build());
        }
    }
}
