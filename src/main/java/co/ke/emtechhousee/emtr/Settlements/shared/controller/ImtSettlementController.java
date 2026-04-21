package co.ke.emtechhousee.emtr.Settlements.shared.controller;

import co.ke.emtechhousee.emtr.Settlements.shared.dto.ImtSettleRequest;
import co.ke.emtechhousee.emtr.Settlements.IMTS.ImtSettlementService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@Slf4j
@RestController
@RequestMapping("/api/v1/imt/settle")
@RequiredArgsConstructor
@CrossOrigin
public class ImtSettlementController {

    private final ImtSettlementService imtSettlementService;

    /**
     * POST /api/v1/imt/settle/moneygram
     *
     * <p>Reads IMT files for the given GL maintenance ID and date, reconciles,
     * writes the settlement XLSX, updates the monthly workbook, and persists
     * Settlements + DailySettlementSummary rows to the database.
     */
    @PostMapping("/moneygram")
    public ResponseEntity<String> settleMoneygram(@RequestBody ImtSettleRequest request) {
        log.info("POST /api/v1/imt/settle/moneygram — glId={}, date={}",
                request.getGlMaintenanceId(), request.getReconDate());
        String result = imtSettlementService.settleMoneygram(request);
        return ResponseEntity.ok(result);
    }

    /**
     * POST /api/v1/imt/settle/western-union
     *
     * <p>Same pipeline as above but for Western Union (three input files).
     */
    @PostMapping("/western-union")
    public ResponseEntity<String> settleWesternUnion(@RequestBody ImtSettleRequest request) {
        log.info("POST /api/v1/imt/settle/western-union — glId={}, date={}",
                request.getGlMaintenanceId(), request.getReconDate());
        String result = imtSettlementService.settleWesternUnion(request);
        return ResponseEntity.ok(result);
    }
}
