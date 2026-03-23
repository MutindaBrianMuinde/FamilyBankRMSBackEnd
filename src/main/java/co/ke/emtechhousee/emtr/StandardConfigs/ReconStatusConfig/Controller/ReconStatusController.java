package co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.Controller;

import co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.DTO.ReconStatusDTO;
import co.ke.emtechhousee.emtr.StandardConfigs.ReconStatusConfig.Service.ReconStatusService;
import co.ke.emtechhousee.emtr.Utils.EntityResponse;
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
    public ResponseEntity<EntityResponse<?>> addNewReconStatus(@RequestBody ReconStatusDTO reconStatusDTO) {
        EntityResponse<?> response = reconStatusService.addNewReconStatus(reconStatusDTO);
        return ResponseEntity.ok(response);
    }

    @GetMapping(path = "/all")
    public ResponseEntity<EntityResponse<Map<String, Object>>> getAllReconStatuses(@RequestParam Integer page, @RequestParam Integer size) {
        Pageable pageable = PageRequest.of(page, size);
        EntityResponse<Map<String, Object>> response = reconStatusService.getAllReconStatuses(pageable);
        return ResponseEntity.ok(response);
    }

    @GetMapping(path = "/fetch-by-module-type")
    public ResponseEntity<EntityResponse<Map<String, Object>>> getByModuleType(@RequestParam Integer page, @RequestParam Integer size, @RequestParam("moduleTypeId") Long moduleTypeId) {
        Pageable pageable = PageRequest.of(page, size);
        EntityResponse<Map<String, Object>> response = reconStatusService.getByModuleType(pageable, moduleTypeId);
        return ResponseEntity.ok(response);
    }

    @PutMapping(path = "/update")
    public ResponseEntity<EntityResponse<?>> updateReconStatus(@RequestBody ReconStatusDTO reconStatusDTO) {
        EntityResponse<?> response = reconStatusService.updateReconStatus(reconStatusDTO);
        return ResponseEntity.ok(response);
    }

    @PutMapping(path = "/soft-delete")
    public ResponseEntity<EntityResponse<?>> softDeleteReconStatus(@RequestParam("id") Long id, @RequestParam("moduleTypeId") Long moduleTypeId) {
        EntityResponse<?> response = reconStatusService.softDeleteReconStatus(id);
        return ResponseEntity.ok(response);
    }

    @PutMapping(path = "/restore")
    public ResponseEntity<EntityResponse<?>> restoreReconStatus(@RequestParam("id") Long id, @RequestParam("moduleTypeId") Long moduleTypeId) {
        EntityResponse<?> response = reconStatusService.restoreReconStatus(id);
        return ResponseEntity.ok(response);
    }

    @GetMapping(value = "/search")
    public ResponseEntity<EntityResponse<Map<String, Object>>> search(@RequestParam Integer page, @RequestParam Integer size, @RequestParam String searchValue) {
        Pageable pageable = PageRequest.of(page, size);
        EntityResponse<Map<String, Object>> response = reconStatusService.search(pageable, searchValue);
        return ResponseEntity.ok().body(response);
    }

    @DeleteMapping(path = "/permanent-delete")
    public ResponseEntity<EntityResponse<?>> permanentlyDeleteReconStatus(@RequestParam("id") Long id, @RequestParam("moduleTypeId") Long moduleTypeId) {
        EntityResponse<?> response = reconStatusService.permanentlyDeleteReconStatus(id);
        return ResponseEntity.ok(response);
    }
}
