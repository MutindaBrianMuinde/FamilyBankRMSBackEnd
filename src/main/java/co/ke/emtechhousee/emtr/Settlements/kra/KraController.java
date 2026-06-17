package co.ke.emtechhousee.emtr.Settlements.kra;

import co.ke.emtechhousee.emtr.Settlements.kra.records.KraRequest;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ApiResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Date;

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

    @PostMapping("/kra/settlement/test")
    public ResponseEntity<ApiResponse> kraSettlementTest(@RequestBody KraRequest kraRequest) {
        var kraSettlement=   kraService.preprocessKraFiles(kraRequest.glMaintenanceId(),kraRequest.reconDate());
        return ResponseEntity.status(HttpStatus.CREATED).body(new ApiResponse<>(true,kraSettlement,201,"Success", LocalDateTime.now().toString()));
    }

    @GetMapping("/kra/summarry")
    public ResponseEntity<ApiResponse> kraSummarry(@RequestParam Long glMaintenanceId,
                                                   @RequestParam
                                                   @DateTimeFormat(pattern = "yyyy-MM-dd")
                                                   Date reconDate) {
        var kraSmmary=kraService.generateKRApostingFile(glMaintenanceId,reconDate);
        return ResponseEntity.status(HttpStatus.OK).body(new ApiResponse<>(true,kraSmmary,201,"Success", LocalDateTime.now().toString()));
    }
}
