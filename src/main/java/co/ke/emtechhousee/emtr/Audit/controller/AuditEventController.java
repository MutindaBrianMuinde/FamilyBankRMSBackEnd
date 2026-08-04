package co.ke.emtechhousee.emtr.Audit.controller;

import co.ke.emtechhousee.emtr.Audit.dto.AuditEventFilterRequest;
import co.ke.emtechhousee.emtr.Audit.service.AuditEventService;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

@CrossOrigin
@RestController
@RequestMapping("api/v2/audit")
@RequiredArgsConstructor
public class AuditEventController {

    private final AuditEventService service;

    @GetMapping("/get-by-date")
    public ResponseEntity<ApiResponse<?>> getByDate(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(defaultValue = "0")           int    page,
            @RequestParam(defaultValue = "15")          int    size,
            @RequestParam(defaultValue = "timestamp")   String sortBy,
            @RequestParam(defaultValue = "desc")        String direction
    ) {
        return ResponseEntity.ok(service.getByDate(date, page, size, sortBy, direction));
    }

    @GetMapping("/filter")
    public ResponseEntity<ApiResponse<?>> filter(AuditEventFilterRequest req) {
        return ResponseEntity.ok(service.filter(req));
    }
}
