package co.ke.emtechhousee.emtr.ReconEngine.utils.pesalinkutils.controller;

import co.ke.emtechhousee.emtr.ReconEngine.utils.pesalinkutils.dtos.SeedSerialTrackerRequest;
import co.ke.emtechhousee.emtr.ReconEngine.utils.pesalinkutils.models.SerialTracker;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/api/v1/serial")
@RequiredArgsConstructor
public class PesalinkSerialController {

    private final SerialTrackerService serialTrackerService;

    @PostMapping("/seed")
    public ResponseEntity<?> seed(@RequestBody SeedSerialTrackerRequest req) {
        SerialTracker saved = serialTrackerService.upsert(req);
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of(
                "message", "SerialTracker seeded/updated successfully",
                "id", saved.getId(),
                "boundaryTranId", saved.getBoundaryTranId(),
                "closingRunningBalance", saved.getClosingRunningBalance()
        ));
    }

    @PutMapping("/update")
    public ResponseEntity<?> update(@RequestBody SeedSerialTrackerRequest req) {
        SerialTracker saved = serialTrackerService.upsert(req);
        return ResponseEntity.ok(Map.of(
                "message", "SerialTracker updated successfully",
                "id", saved.getId(),
                "boundaryTranId", saved.getBoundaryTranId(),
                "closingRunningBalance", saved.getClosingRunningBalance()
        ));
    }

    @GetMapping("/current")
    public ResponseEntity<?> current(@RequestParam Long moduleTypeId,
                                     @RequestParam Long sessionId,
                                     @RequestParam String reconDate) {
        return serialTrackerService.getCurrent(moduleTypeId, sessionId, reconDate)
                .<ResponseEntity<?>>map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(Map.of("message", "No SerialTracker found for provided keys")));
    }
}
