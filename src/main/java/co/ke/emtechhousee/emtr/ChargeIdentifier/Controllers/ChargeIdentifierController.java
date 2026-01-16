package co.ke.emtechhousee.emtr.ChargeIdentifier.Controllers;

import co.ke.emtechhousee.emtr.ChargeIdentifier.DTOS.ChargeIdentifierRequestDTO;
import co.ke.emtechhousee.emtr.ChargeIdentifier.Models.ChargeIdentifier;
import co.ke.emtechhousee.emtr.ChargeIdentifier.Services.ChargeIdentifierService;
import co.ke.emtechhousee.emtr.StandardConfigs.FileConfigs.Enums.SourceType;
import co.ke.emtechhousee.emtr.SystemConfigurations.ReconFileConfig.Data.Http.Response.FileConfigEntityResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/charge-identifiers")
@RequiredArgsConstructor
public class ChargeIdentifierController {

    private final ChargeIdentifierService chargeIdentifierService;

    @PostMapping("/create")
    public ResponseEntity<FileConfigEntityResponse> createChargeConfig(
            @RequestBody ChargeIdentifierRequestDTO request) throws Exception {

        chargeIdentifierService.create(request);

        return ResponseEntity.ok(
                FileConfigEntityResponse.builder()
                        .statusCode(HttpStatus.OK.value())
                        .message("Charge identifier created successfully")
                        .build()
        );
    }

    @GetMapping("/exists")
    public ResponseEntity<FileConfigEntityResponse> existsChargeIdentifier(
            @RequestParam Long glMaintenanceId,
            @RequestParam SourceType sourceType) {

        boolean exists = chargeIdentifierService.existsForGlAndSource(glMaintenanceId, sourceType);

        return ResponseEntity.ok(
                FileConfigEntityResponse.builder()
                        .statusCode(HttpStatus.OK.value())
                        .message(exists ? "FOUND" : "NOT_FOUND")
                        .build()
        );
    }

}

