package co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.services;

import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.GFRProductConfigRequest;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.AiMappingField;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.AiMappingRequest;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.AiRegexRequest;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.PreviewRequest;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.dtos.request.rrnbuilder.ReferencePipelineRequest;
import co.ke.emtechhousee.emtr.Utils.GlobalFileReader.management.repos.GFRProductConfigRepo;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Parameter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.Map;

@Slf4j
@CrossOrigin
@RestController
@RequestMapping("api/v1/gfr")
public class GFRController {
    private final GFRService gfrService;
    private final GfrAiMappingService aiMappingService;
    private final GfrAiRegexService aiRegexService;
    private final GFRProductConfigRepo repo;
    private final ObjectMapper objectMapper;

    public GFRController(GFRService gfrService, GfrAiMappingService aiMappingService,
                         GfrAiRegexService aiRegexService,
                         GFRProductConfigRepo repo, ObjectMapper objectMapper) {
        this.gfrService = gfrService;
        this.aiMappingService = aiMappingService;
        this.aiRegexService = aiRegexService;
        this.repo = repo;
        this.objectMapper = objectMapper;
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

    // ── AI-assisted column mapping ──────────────────────────────────────────
    // The model call runs in the background: these endpoints return a jobId that
    // the client polls, so slow models cannot trip the gateway timeout.

    @PostMapping("ai/map")
    public ResponseEntity<?> mapWithAi(@RequestBody AiMappingRequest request) {
        try {
            return ResponseEntity.accepted().body(aiMappingService.startTextJob(request));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    @PostMapping(value = "ai/map/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> mapFileWithAi(@RequestParam("file") MultipartFile file,
                                           @RequestParam("fields") String fieldsJson) {
        try {
            List<AiMappingField> fields = objectMapper.readValue(fieldsJson, new TypeReference<List<AiMappingField>>() {});
            return ResponseEntity.accepted().body(aiMappingService.startFileJob(file, fields));
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        } catch (IOException e) {
            return ResponseEntity.badRequest().body(Map.of("message", "Invalid fields payload: " + e.getMessage()));
        }
    }

    @GetMapping("ai/map/jobs/{jobId}")
    public ResponseEntity<?> getAiMappingJob(@PathVariable String jobId) {
        try {
            return ResponseEntity.ok(aiMappingService.getJob(jobId));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.notFound().build();
        }
    }

    /** Writes an RRN extraction regex from sample values and their expected output. */
    @PostMapping("ai/rrn-regex")
    public ResponseEntity<?> generateRrnRegex(@RequestBody AiRegexRequest request) {
        try {
            return ResponseEntity.ok(aiRegexService.generate(request));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        } catch (IllegalStateException e) {
            log.warn("AI regex generation failed: {}", e.getMessage());
            return ResponseEntity.status(502).body(Map.of("message", e.getMessage()));
        }
    }

    /** Builds the RRN regex locally from the samples, without a model. User-triggered only. */
    @PostMapping("ai/rrn-regex/local")
    public ResponseEntity<?> generateRrnRegexLocal(@RequestBody AiRegexRequest request) {
        try {
            return ResponseEntity.ok(aiRegexService.generateLocal(request));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        } catch (IllegalStateException e) {
            log.warn("Local regex generation failed: {}", e.getMessage());
            return ResponseEntity.status(422).body(Map.of("message", e.getMessage()));
        }
    }

}
