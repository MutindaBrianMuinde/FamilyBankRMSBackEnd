package co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.Controller;

import co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.DTO.ReconStatusDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.DTO.ReviewAction;
import co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.DTO.ReviewRequestDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.Model.ReconStatus;
import co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.Service.ReconStatusService;
import co.ke.emtechhousee.emtr.Utils.EntityResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@Slf4j
@RequiredArgsConstructor
@RequestMapping(path = "/api/v1/recon-status-config")
public class ReconStatusController {
    private final ReconStatusService reconStatusService;

    @PostMapping
    public ResponseEntity<EntityResponse<?>> addNewReconStatus(@RequestBody @Valid ReconStatusDTO reconStatusDTO) {
        EntityResponse<?> response = reconStatusService.addNewReconStatus(reconStatusDTO);
        return ResponseEntity.ok(response);
    }

    @PutMapping(path = "/review")
    public ResponseEntity<EntityResponse<?>> reviewReconStatus(@RequestBody @Valid ReviewRequestDTO reviewRequestDTO) {
        EntityResponse<?> response = reconStatusService.reviewReconStatus(reviewRequestDTO);
        return ResponseEntity.ok(response);
    }

    @GetMapping(path = "/all")
    public ResponseEntity<EntityResponse<Map<String, Object>>> getAllReconStatuses(
            @RequestParam("page") Integer page,
            @RequestParam("size") Integer size,
            @RequestParam(required = false, name = "status") String status
    ) {
        Pageable pageable = PageRequest.of(page, size);
        EntityResponse<Map<String, Object>> response = reconStatusService.getAllReconStatuses(pageable, status);
        return ResponseEntity.ok(response);
    }

    @GetMapping(path = "/id/{id}")
    public ResponseEntity<EntityResponse<ReconStatus>> getById(@PathVariable Long id) {
        EntityResponse<ReconStatus> response = reconStatusService.getById(id);
        return ResponseEntity.ok(response);
    }

    @GetMapping(path = "/fetch-by-module-type")
    public ResponseEntity<EntityResponse<Map<String, Object>>> getByModuleType(
            @RequestParam("page") Integer page,
            @RequestParam("size") Integer size,
            @RequestParam("moduleTypeId") Long moduleTypeId,
            @RequestParam(required = false, name = "status") String status
    ) {
        Pageable pageable = PageRequest.of(page, size);
        EntityResponse<Map<String, Object>> response = reconStatusService.getByModuleType(pageable, moduleTypeId, status);
        return ResponseEntity.ok(response);
    }

    @PutMapping(path = "/update")
    public ResponseEntity<EntityResponse<?>> updateReconStatus(@RequestBody @Valid ReconStatusDTO reconStatusDTO) {
        EntityResponse<?> response = reconStatusService.updateReconStatus(reconStatusDTO);
        return ResponseEntity.ok(response);
    }

    @PutMapping(path = "/soft-delete")
    public ResponseEntity<EntityResponse<?>> softDeleteReconStatus(
            @RequestParam("id") Long id,
            @RequestParam("moduleTypeId") Long moduleTypeId  //Used by Spring Security for module access control
    ) {
        EntityResponse<?> response = reconStatusService.markReconStatusForDeactivation(id);
        return ResponseEntity.ok(response);
    }

    @PutMapping(path = "/restore")
    public ResponseEntity<EntityResponse<?>> restoreReconStatus(
            @RequestParam("id") Long id,
            @RequestParam("moduleTypeId") Long moduleTypeId  //Used by Spring Security for module access control
    ) {
        EntityResponse<?> response = reconStatusService.markReconStatusForRestoration(id);
        return ResponseEntity.ok(response);
    }

    @GetMapping(value = "/search")
    public ResponseEntity<EntityResponse<Map<String, Object>>> search(
            @RequestParam("page") Integer page,
            @RequestParam("size") Integer size,
            @RequestParam("searchValue") String searchValue,
            @RequestParam(required = false, name = "status") String status
    ) {
        Pageable pageable = PageRequest.of(page, size);
        EntityResponse<Map<String, Object>> response = reconStatusService.search(pageable, searchValue, status);
        return ResponseEntity.ok().body(response);
    }

    @DeleteMapping(path = "/permanent-delete")
    public ResponseEntity<EntityResponse<?>> permanentlyDeleteReconStatus(
            @RequestParam("id") Long id,
            @RequestParam("moduleTypeId") Long moduleTypeId  //Used by Spring Security for module access control
    ) {
        EntityResponse<?> response = reconStatusService.markReconStatusForDeletion(id);
        return ResponseEntity.ok(response);
    }
}
