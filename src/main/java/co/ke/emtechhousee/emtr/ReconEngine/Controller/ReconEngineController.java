package co.ke.emtechhousee.emtr.ReconEngine.Controller;

import co.ke.emtechhousee.emtr.ReconEngine.dtos.ReconRequest;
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

    @PostMapping("/init")
    public ResponseEntity<?> initiateReconciliation(@RequestBody ReconRequest reconRequest) throws Exception {
            return ResponseEntity.ok(
                    reconciliationEngine.executeReconciliation(reconRequest.getModuleTypeId(), reconRequest.getProcessingDate())
            );
        }

}
