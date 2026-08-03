package co.ke.emtechhousee.emtr.Audit.controller;

import co.ke.emtechhousee.emtr.Audit.dto.AuditEventFilterRequest;
import co.ke.emtechhousee.emtr.Audit.service.AuditEventService;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

/**
 * REST controller for the new audit trail.
 * Base path: /api/v2/audit
 *
 * Versioned separately from the legacy /api/v1/audit so both can coexist
 * during migration.
 */
@CrossOrigin
@RestController
@RequestMapping("api/v2/audit")
@RequiredArgsConstructor
public class AuditEventController {

    private final AuditEventService service;

    /**
     * GET /api/v2/audit/get-by-date?date=2026-08-03&page=0&size=15&sortBy=timestamp&direction=desc
     *
     * Parity endpoint with the legacy controller — drop-in replacement.
     */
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

    /**
     * GET /api/v2/audit/filter
     *
     * Full filter endpoint — supports all dimensions the frontend filter
     * toolbar exposes: date range, category, severity, status, actor, resource.
     *
     * Query params (all optional):
     *   from, to       — ISO-8601 instants
     *   category       — RECONCILIATION | SETTLEMENT | SECURITY | REPORTING | CONFIGURATION
     *   severity       — INFO | WARNING | ERROR | CRITICAL
     *   status         — SUCCESS | FAILURE | BLOCKED | PENDING
     *   actor          — partial email match
     *   resource       — partial match on resource / resourceId / resourceName
     *   page, size, sortBy, direction
     */
    @GetMapping("/filter")
    public ResponseEntity<ApiResponse<?>> filter(AuditEventFilterRequest req) {
        return ResponseEntity.ok(service.filter(req));
    }
}
