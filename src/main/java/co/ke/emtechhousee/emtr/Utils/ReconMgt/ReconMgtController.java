package co.ke.emtechhousee.emtr.Utils.ReconMgt;

import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

@CrossOrigin
@RestController
@RequestMapping("/api/v1/recon-management")
@Tag(name = "ReconManagement Endpoints")
public class ReconMgtController {
    private final ReconMgtService  reconMgtService;

    public ReconMgtController(ReconMgtService reconMgtService) {
        this.reconMgtService = reconMgtService;
    }

    @GetMapping("/allRecordsByType")
    public ResponseEntity<?> fetchAllRecords(String type){
        return ResponseEntity.ok().body(this.reconMgtService.getAllReconciliationsByName(type));
    }

    @GetMapping("/recon-management-records-by-recon-type")
    public ResponseEntity<?> fetchReconManagementRecordsByReconType(@RequestParam(required = false) String type){
        AtomicReference<ReconMgt> response = new AtomicReference<>(new ReconMgt());
        if (Objects.equals(type, "ALL")){
            response.set(reconMgtService.getAllRecords());
        }else{
            response.set(reconMgtService.getAllReconciliationsByName(type));
        }

        return ResponseEntity.ok().body(response.get());
    }

}
