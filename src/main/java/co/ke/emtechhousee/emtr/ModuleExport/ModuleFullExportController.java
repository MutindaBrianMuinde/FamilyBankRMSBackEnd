package co.ke.emtechhousee.emtr.ModuleExport;

import co.ke.emtechhousee.emtr.Utils.EntityResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.NoSuchElementException;

@RestController
@RequestMapping("/api/v1/module-export")
@RequiredArgsConstructor
@Slf4j
public class ModuleFullExportController {

    private final ModuleFullExportService moduleFullExportService;

    @GetMapping("/{moduleTypeId}")
    public ResponseEntity<EntityResponse<?>> exportModule(@PathVariable Long moduleTypeId) {
        try {
            Map<String, Object> data = moduleFullExportService.exportModuleWithChildren(moduleTypeId);

            return ResponseEntity.ok(EntityResponse.builder()
                    .statusCode(HttpStatus.OK.value())
                    .message("Module export generated successfully")
                    .entity(data)
                    .build());
        } catch (NoSuchElementException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(EntityResponse.builder()
                    .statusCode(HttpStatus.NOT_FOUND.value())
                    .message(e.getMessage())
                    .build());
        } catch (Exception e) {
            log.error("Error exporting module {}: {}", moduleTypeId, e.getMessage(), e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(EntityResponse.builder()
                    .statusCode(HttpStatus.INTERNAL_SERVER_ERROR.value())
                    .message("Error generating module export")
                    .build());
        }
    }

    @GetMapping("/gl/{glMaintenanceId}")
    public ResponseEntity<EntityResponse<?>> exportGl(@PathVariable Long glMaintenanceId) {
        try {
            Map<String, Object> data = moduleFullExportService.exportGlWithChildren(glMaintenanceId);

            return ResponseEntity.ok(EntityResponse.builder()
                    .statusCode(HttpStatus.OK.value())
                    .message("GL export generated successfully")
                    .entity(data)
                    .build());
        } catch (NoSuchElementException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(EntityResponse.builder()
                    .statusCode(HttpStatus.NOT_FOUND.value())
                    .message(e.getMessage())
                    .build());
        } catch (Exception e) {
            log.error("Error exporting gl {}: {}", glMaintenanceId, e.getMessage(), e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(EntityResponse.builder()
                    .statusCode(HttpStatus.INTERNAL_SERVER_ERROR.value())
                    .message("Error generating GL export")
                    .build());
        }
    }

    @PostMapping("/import")
    public ResponseEntity<EntityResponse<?>> importModule(@RequestBody Map<String, Object> payload) {
//        try {
            Map<String, Object> data = moduleFullExportService.importModuleWithChildren(payload);

            return ResponseEntity.ok(EntityResponse.builder()
                    .statusCode(HttpStatus.OK.value())
                    .message("Module import completed successfully")
                    .entity(data)
                    .build());
//        }
//        catch (IllegalArgumentException e) {
//            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(EntityResponse.builder()
//                    .statusCode(HttpStatus.BAD_REQUEST.value())
//                    .message(e.getMessage())
//                    .build());
//        } catch (Exception e) {
//            log.error("Error importing module export payload: {}", e.getMessage(), e);
//            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(EntityResponse.builder()
//                    .statusCode(HttpStatus.INTERNAL_SERVER_ERROR.value())
//                    .message("Error importing module export payload")
//                    .build());
//        }
    }

    @PostMapping("/gl/import")
    public ResponseEntity<EntityResponse<?>> importGl(
            @RequestParam Long moduleTypeId,
            @RequestBody Map<String, Object> payload
    ) {
        try {
            Map<String, Object> data = moduleFullExportService.importGlWithChildren(moduleTypeId, payload);

            return ResponseEntity.ok(EntityResponse.builder()
                    .statusCode(HttpStatus.OK.value())
                    .message("GL import completed successfully")
                    .entity(data)
                    .build());
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(EntityResponse.builder()
                    .statusCode(HttpStatus.BAD_REQUEST.value())
                    .message(e.getMessage())
                    .build());
        } catch (NoSuchElementException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(EntityResponse.builder()
                    .statusCode(HttpStatus.NOT_FOUND.value())
                    .message(e.getMessage())
                    .build());
        } catch (Exception e) {
            log.error("Error importing gl export payload into module {}: {}", moduleTypeId, e.getMessage(), e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(EntityResponse.builder()
                    .statusCode(HttpStatus.INTERNAL_SERVER_ERROR.value())
                    .message("Error importing GL export payload")
                    .build());
        }
    }

    @DeleteMapping("/{moduleTypeId}/hard-delete")
    public ResponseEntity<EntityResponse<?>> hardDeleteModule(@PathVariable Long moduleTypeId) {
        try {
            Map<String, Object> data = moduleFullExportService.hardDeleteModuleWithChildren(moduleTypeId);
            return ResponseEntity.ok(EntityResponse.builder()
                    .statusCode(HttpStatus.OK.value())
                    .message("Module hard delete completed successfully")
                    .entity(data)
                    .build());
        } catch (NoSuchElementException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(EntityResponse.builder()
                    .statusCode(HttpStatus.NOT_FOUND.value())
                    .message(e.getMessage())
                    .build());
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(EntityResponse.builder()
                    .statusCode(HttpStatus.BAD_REQUEST.value())
                    .message(e.getMessage())
                    .build());
        } catch (Exception e) {
            log.error("Error hard deleting module {}: {}", moduleTypeId, e.getMessage(), e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(EntityResponse.builder()
                    .statusCode(HttpStatus.INTERNAL_SERVER_ERROR.value())
                    .message("Error hard deleting module")
                    .build());
        }
    }
}
