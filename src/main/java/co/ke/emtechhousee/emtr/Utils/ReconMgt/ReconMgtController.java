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




}
