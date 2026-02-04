package co.ke.emtechhousee.emtr.Utils.ReconMgt;

import co.ke.emtechhousee.emtr.Utils.EntityResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.AllArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

@AllArgsConstructor
@CrossOrigin
@RestController
@RequestMapping("/api/v1/recon-management")
@Tag(name = "ReconManagement Endpoints")
public class ReconMgtController {
    private final ReconMgtService  reconMgtService;
    @GetMapping("/recon-mgt-records")
    public ResponseEntity<?> fetchReconMgtRecordsByModuleId(
            @RequestParam("moduleTypeId") Long moduleTypeId,
            @RequestParam("page") int page,
            @RequestParam("size") int size
    ) {
        try {
            return reconMgtService.fetchAllReconMgtRecords(moduleTypeId, page, size);
        }  catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(EntityResponse.builder()
                            .message("Error fetching recon management records.")
                            .statusCode(HttpStatus.INTERNAL_SERVER_ERROR.value())
                            .build());
        }
    }
}
