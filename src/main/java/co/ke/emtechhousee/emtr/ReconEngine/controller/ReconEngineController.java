package co.ke.emtechhousee.emtr.ReconEngine.controller;

import co.ke.emtechhousee.emtr.ReconEngine.dtos.ManualMatchRequestDto;
import co.ke.emtechhousee.emtr.ReconEngine.dtos.ManualMatchResult;
import co.ke.emtechhousee.emtr.ReconEngine.dtos.ReconRequest;
import co.ke.emtechhousee.emtr.ReconEngine.services.ManualMatcher;
import co.ke.emtechhousee.emtr.ReconEngine.services.ReconciliationEngine;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RequiredArgsConstructor
@RequestMapping("api/v1/recon")
@RestController
@CrossOrigin
public class ReconEngineController {

    private final ReconciliationEngine reconciliationEngine;
    private final ManualMatcher manualMatcher;

//    @PostMapping("/manual-match")
//    public ResponseEntity<?> manualMatch(@RequestBody ManualMatchRequestDto request) {
//        ManualMatchResult result = manualMatcher.createManualMatchRequest(request);
//        return ResponseEntity.ok(result);
//    }

    @PostMapping("/init")
    public ResponseEntity<?> initiateReconciliation(@RequestBody ReconRequest reconRequest) throws Exception {
            return ResponseEntity.ok(
                    reconciliationEngine.executeReconciliation(reconRequest.getModuleTypeId(), reconRequest.getProcessingDate())
            );
        }


}
