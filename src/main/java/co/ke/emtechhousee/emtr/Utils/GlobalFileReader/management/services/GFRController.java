package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.services;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.GFRProductConfigRequest;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.PreviewRequest;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.rrnbuilder.ReferencePipelineRequest;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.repos.GFRProductConfigRepo;
import io.swagger.v3.oas.annotations.Parameter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;

@Slf4j
@CrossOrigin
@RestController
@RequestMapping("api/v1/gfr")
public class GFRController {
    private final GFRService gfrService;
    private final GFRProductConfigRepo repo;

    public GFRController(GFRService gfrService, GFRProductConfigRepo repo) {
        this.gfrService = gfrService;
        this.repo = repo;
    }

    @PostMapping("add")
    public ResponseEntity<?> addGFRConfig(@RequestBody GFRProductConfigRequest request) {
        gfrService.addGFRConfiguration(request);
        return ResponseEntity.ok().build();
    }

    @PutMapping("update")
    public ResponseEntity<?> updateGFRConfig(@RequestBody GFRProductConfigRequest request) {
        gfrService.updateGFRConfiguration(request);
        return ResponseEntity.ok().build();
    }

    @GetMapping("fileTypes")
    public ResponseEntity<?> getGFRFileTypes() {
        return ResponseEntity.ok(gfrService.getGFRFileTypes());
    }

    @GetMapping("reconTypes")
    public ResponseEntity<?> getGFRReconTypes() {
        return ResponseEntity.ok(gfrService.getGFRReconTypes());
    }

    @GetMapping()
    public ResponseEntity<?> getAllGFRConfigs(@RequestParam int page, @RequestParam int size, @RequestParam(required = false) String sort, @RequestParam(required = false) String searchTerm) {
        return ResponseEntity.ok(gfrService.getAllGFRConfigs(page, size, sort, searchTerm));
    }

    @GetMapping("bridge-columns")
    public ResponseEntity<?> getBridgeFileColumns(@RequestParam Long glMaintenanceId) {
        return ResponseEntity.ok(gfrService.getBridgeFileColumnNames(glMaintenanceId));
    }

    @GetMapping("{id}")
    public ResponseEntity<?> getGFRConfigByProductConfig(@PathVariable Long id) {
        return ResponseEntity.ok(gfrService.getGFRConfigByProductConfig(id));
    }

    @DeleteMapping("{id}")
    public ResponseEntity<?> deleteGFRConfig(@PathVariable Long id) {
        gfrService.deleteGFRConfiguration(id);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/preview")
    public ResponseEntity<?> previewGFRConfig(
            @RequestBody GFRProductConfigRequest previewRequest,
             @Parameter(description = "YYYY-MM-dd") @RequestParam String reconDate,
            @RequestParam int page, @RequestParam int size,
            @RequestParam(required = false) String sort,
            @RequestParam(required = false) String direction,
            @RequestParam(required = false) String searchValue,
            @RequestParam(required = false) String previewId ) throws IOException {
        return ResponseEntity.ok(gfrService.previewGFRConfig(previewRequest, reconDate, page, size, sort, direction, searchValue, previewId));
    }

    @PostMapping("preview/rrn")
    public ResponseEntity<?> previewGFRRN(
            @RequestBody GFRProductConfigRequest configRequest,
            @Parameter(description = "YYYY-MM-dd") @RequestParam String reconDate,
            @RequestParam String previewId,
            @RequestParam int page,
            @RequestParam int size,
            @RequestParam(required = false) String sort,
            @RequestParam(required = false) String direction,
            @RequestParam(required = false) String searchValue) throws IOException {
        return ResponseEntity.ok(gfrService.previewGFRRN(configRequest, reconDate, previewId, page, size, sort, direction, searchValue));
    }

    @PostMapping("preview/balance")
    public ResponseEntity<?> previewGFRBalance(
            @RequestBody GFRProductConfigRequest configRequest,
            @Parameter(description = "YYYY-MM-dd") @RequestParam String reconDate,
            @RequestParam String previewId) throws IOException {
        return ResponseEntity.ok(gfrService.previewGFRBalance(configRequest, reconDate, previewId));
    }

}
