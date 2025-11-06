package co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.controller;

import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.dto.*;
import co.ke.emtechhousee.emtr.StandardConfigs.GlMaintenanceConfigs.services.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import lombok.*;


import java.util.List;

@RestController
@RequestMapping("/api/v1/gl-maintenance")
@RequiredArgsConstructor
public class GlMaintenanceController {

    private final GlMaintenanceService service;
    private final ExcelService excelService;


    @PostMapping
    public ResponseEntity<GlMaintenanceDTO> createGlMaintenance(@Valid @RequestBody GlMaintenanceDTO dto) {
        GlMaintenanceDTO created = service.createGlMaintenance(dto);
        return new ResponseEntity<>(created, HttpStatus.CREATED);
    }

    @PutMapping("/{id}")
    public ResponseEntity<GlMaintenanceDTO> updateGlMaintenance(
            @PathVariable Long id,
            @Valid @RequestBody GlMaintenanceDTO dto) {
        GlMaintenanceDTO updated = service.updateGlMaintenance(id, dto);
        return ResponseEntity.ok(updated);
    }

    @GetMapping("/{id}")
    public ResponseEntity<GlMaintenanceDTO> getGlMaintenanceById(@PathVariable Long id) {
        GlMaintenanceDTO dto = service.getGlMaintenanceById(id);
        return ResponseEntity.ok(dto);
    }

    @GetMapping
    public ResponseEntity<List<GlMaintenanceDTO>> getAllGlMaintenance() {
        List<GlMaintenanceDTO> list = service.getAllGlMaintenance();
        return ResponseEntity.ok(list);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteGlMaintenance(@PathVariable Long id) {
        service.deleteGlMaintenance(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/status/{status}")
    public ResponseEntity<List<GlMaintenanceDTO>> getGlMaintenanceByStatus(@PathVariable Boolean status) {
        List<GlMaintenanceDTO> list = service.getGlMaintenanceByStatus(status);
        return ResponseEntity.ok(list);
    }


    @GetMapping("/download-template")
    public ResponseEntity<Resource> downloadTemplate() 
    {
        Resource resource = excelService.downloadTemplate();
        
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, 
                        "attachment; filename=gl_maintenance_template.xlsx")
                .contentType(MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(resource);
    }

   @PostMapping(value = "/bulk-import", consumes = "multipart/form-data")
    public ResponseEntity<ExcelImportResponse> bulkImport(@RequestParam("file") MultipartFile file) {
        if (file.isEmpty()) {
            ExcelImportResponse response = new ExcelImportResponse();
            response.setMessage("Please select a file to upload");
            return ResponseEntity.badRequest().body(response);
        }

        ExcelImportResponse response = excelService.importGlMaintenance(file);
        return ResponseEntity.ok(response);
    }

}