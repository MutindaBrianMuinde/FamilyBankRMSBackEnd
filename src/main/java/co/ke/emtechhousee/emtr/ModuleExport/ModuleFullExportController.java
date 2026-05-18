package co.ke.emtechhousee.emtr.ModuleExport;

import co.ke.emtechhousee.emtr.Utils.EntityResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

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
}
