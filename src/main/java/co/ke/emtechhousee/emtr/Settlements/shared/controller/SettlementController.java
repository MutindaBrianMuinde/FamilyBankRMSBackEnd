package co.ke.emtechhousee.emtr.Settlements.shared.controller;

import co.ke.emtechhousee.emtr.Settlements.shared.dto.SettlementProcessRequest;
import co.ke.emtechhousee.emtr.Settlements.shared.dto.SettlementProcessResponse;
import co.ke.emtechhousee.emtr.Settlements.shared.service.SettlementService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@Slf4j
@RestController
@RequestMapping("/api/v1/settlements")
@RequiredArgsConstructor
public class SettlementController {

    private final SettlementService settlementService;

    @PostMapping("/process")
    public ResponseEntity<SettlementProcessResponse> processSettlement(
            @RequestBody SettlementProcessRequest request) {

        log.info("Received settlement process request: moduleTypeId={}, date={}",
                request.getModuleTypeId(), request.getSettlementDate());

        SettlementProcessResponse response = settlementService.process(request);
        return ResponseEntity.ok(response);
    }
}