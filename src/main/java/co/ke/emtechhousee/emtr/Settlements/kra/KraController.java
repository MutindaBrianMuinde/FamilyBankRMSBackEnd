package co.ke.emtechhousee.emtr.Settlements.kra;

import co.ke.emtechhousee.emtr.Settlements.kra.records.KraRequest;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ApiResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.LocalDateTime;

@RestController
@RequestMapping("/api/v1/kra")
@RequiredArgsConstructor
@Slf4j
public class KraController {
    private final KraService kraService;

    @PostMapping("/kra/settlement")
    public ResponseEntity<ApiResponse> kraSettlement(@RequestBody KraRequest kraRequest) {
     var kraSettlement=   kraService.settlement(kraRequest.glMaintenanceId(),kraRequest.reconDate());
        return ResponseEntity.status(HttpStatus.CREATED).body(new ApiResponse<>(true,kraSettlement,201,"Success", LocalDateTime.now().toString()));
    }

    @GetMapping("/kra/summarry")
    public ResponseEntity<ApiResponse> kraSummarry(@RequestBody KraRequest kraRequest) {
        var kraSmmary=kraService.generateKRApostingFile(kraRequest.glMaintenanceId(),kraRequest.reconDate());
        return ResponseEntity.status(HttpStatus.OK).body(new ApiResponse<>(true,kraSmmary,201,"Success", LocalDateTime.now().toString()));
    }
}
