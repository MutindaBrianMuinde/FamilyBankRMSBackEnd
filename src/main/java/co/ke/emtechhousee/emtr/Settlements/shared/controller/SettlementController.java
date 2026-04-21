package co.ke.emtechhousee.emtr.Settlements.shared.controller;

import co.ke.emtechhousee.emtr.Settlements.pesalink.dtos.ReviewRow;
import co.ke.emtechhousee.emtr.Settlements.pesalink.processors.CsvGenerator;
import co.ke.emtechhousee.emtr.Settlements.shared.dto.SettlementProcessRequest;
import co.ke.emtechhousee.emtr.Settlements.shared.dto.SettlementTransactionsDTO;
import co.ke.emtechhousee.emtr.Settlements.shared.service.SettlementService;
import co.ke.emtechhousee.emtr.Settlements.visa.service.VisaSettlementReportService;
import co.ke.emtechhousee.emtr.Settlements.visa.service.VisaSettlementService;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleType;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleTypeRepo;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.enums.ReconType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/api/v1/settlements")
@RequiredArgsConstructor
public class SettlementController {

    private final SettlementService          settlementService;
    private final VisaSettlementService      visaSettlementService;
    private final VisaSettlementReportService visaSettlementReportService;
    private final CsvGenerator               csvGenerator;
    private final ModuleTypeRepo             moduleTypeRepo;

    // ── ReconType router ──────────────────────────────────────────────────────

    private boolean isVisa(Long moduleTypeId) {
        return moduleTypeRepo.findById(moduleTypeId)
                .map(mt -> ReconType.VISASETTLEMENTS.equals(mt.getReconType()))
                .orElse(false);
    }

    // ── POST /process ─────────────────────────────────────────────────────────

    @PostMapping("/process")
    public ResponseEntity<?> processSettlement(@RequestBody SettlementProcessRequest request) {
        log.info("Process — moduleTypeId: {}, session: {}, date: {}",
                request.getModuleTypeId(), request.getSessionId(), request.getSettlementDate());

        if (isVisa(request.getModuleTypeId())) {
            return ResponseEntity.ok(visaSettlementService.process(request));
        }
        return ResponseEntity.ok(settlementService.process(request));
    }

    // ── GET /transactions ─────────────────────────────────────────────────────

    @GetMapping("/transactions")
    public ResponseEntity<Page<SettlementTransactionsDTO>> getSettlements(
            @RequestParam(required = false) Long moduleTypeId,
            @RequestParam(required = false) Long sessionId,
            @RequestParam(required = false) String settlementDate,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "settlementDate") String sortBy,
            @RequestParam(defaultValue = "desc") String direction) {

        SettlementProcessRequest request = new SettlementProcessRequest();
        request.setModuleTypeId(moduleTypeId);
        request.setSessionId(sessionId);
        request.setSettlementDate(settlementDate);

        Sort sort = direction.equalsIgnoreCase("asc")
                ? Sort.by(sortBy).ascending()
                : Sort.by(sortBy).descending();

        Pageable pageable = PageRequest.of(page, size, sort);

        if (isVisa(moduleTypeId)) {
            return ResponseEntity.ok(visaSettlementService.fetchSettlements(request, pageable));
        }
        return ResponseEntity.ok(settlementService.fetchSettlementsPaged(request, pageable));
    }

    // ── GET /search ───────────────────────────────────────────────────────────

    @GetMapping("/search")
    public ResponseEntity<Page<SettlementTransactionsDTO>> searchSettlements(
            @RequestParam(required = false) Long moduleTypeId,
            @RequestParam(required = false) Long sessionId,
            @RequestParam(required = false) String settlementDate,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "id") String sortBy,
            @RequestParam(defaultValue = "desc") String direction) {

        SettlementProcessRequest request = new SettlementProcessRequest();
        request.setModuleTypeId(moduleTypeId);
        request.setSessionId(sessionId);
        request.setSettlementDate(settlementDate);

        Sort sort = direction.equalsIgnoreCase("asc")
                ? Sort.by(sortBy).ascending()
                : Sort.by(sortBy).descending();

        Pageable pageable = PageRequest.of(page, size, sort);

        if (isVisa(moduleTypeId)) {
            return ResponseEntity.ok(visaSettlementService.searchSettlements(request, search, pageable));
        }
        return ResponseEntity.ok(settlementService.searchSettlements(request, search, pageable));
    }

    // ── POST /posting-file ────────────────────────────────────────────────────

    @PostMapping("/posting-file")
    public ResponseEntity<byte[]> generatePostingFile(
            @RequestBody SettlementProcessRequest request,
            @RequestParam(required = false) BigDecimal fxRateUsdKes,
            @RequestParam(required = false) String batchNumber) {
        log.info("Posting file — moduleTypeId: {}, session: {}, date: {}",
                request.getModuleTypeId(), request.getSessionId(), request.getSettlementDate());

        if (isVisa(request.getModuleTypeId())) {
            try {
                byte[] file = visaSettlementReportService.generateReport(
                        request.getModuleTypeId(),
                        request.getSettlementDate(),
                        fxRateUsdKes,
                        batchNumber);
                String filename = "visa_posting_" + request.getSettlementDate() + ".xlsm";
                return ResponseEntity.ok()
                        .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                        .header("Content-Type", "application/vnd.ms-excel.sheet.macroEnabled.12")
                        .body(file);
            } catch (Exception e) {
                log.error("Error generating Visa posting file: {}", e.getMessage(), e);
                return ResponseEntity.internalServerError().build();
            }
        }

        Object result = settlementService.generatePostingFile(request);

        if (result instanceof List<?> rows) {
            @SuppressWarnings("unchecked")
            byte[] csv = csvGenerator.generate((List<ReviewRow>) rows);
            String filename = "pesalink_posting_"
                    + request.getSettlementDate()
                    + "_session_" + request.getSessionId() + ".csv";
            return ResponseEntity.ok()
                    .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                    .contentType(MediaType.parseMediaType("text/csv"))
                    .contentLength(csv.length)
                    .body(csv);
        }

        byte[] file = (byte[]) result;
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=posting_file.xlsm")
                .header("Content-Type", "application/vnd.ms-excel.sheet.macroEnabled.12")
                .body(file);
    }

    // ── GET /records ──────────────────────────────────────────────────────────

    @GetMapping("/records")
    public ResponseEntity<?> getSettlementRecords(
            @RequestParam Long moduleTypeId,
            @RequestParam String settlementDate,
            @RequestParam Long sessionId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {

        log.info("Records — moduleTypeId: {}, session: {}, date: {}",
                moduleTypeId, sessionId, settlementDate);

        SettlementProcessRequest request = new SettlementProcessRequest();
        request.setModuleTypeId(moduleTypeId);
        request.setSettlementDate(settlementDate);
        request.setSessionId(sessionId);

        Pageable pageable = PageRequest.of(page, size);
        Page<ReviewRow> records = settlementService.getSettlementRecords(request, pageable);

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("content",       records.getContent());
        response.put("page",          records.getNumber());
        response.put("size",          records.getSize());
        response.put("totalElements", records.getTotalElements());
        response.put("totalPages",    records.getTotalPages());

        return ResponseEntity.ok(response);
    }

    // ── POST /preview ─────────────────────────────────────────────────────────

    @PostMapping("/preview")
    public ResponseEntity<?> previewSettlement(
            @RequestBody SettlementProcessRequest request,
            @RequestParam(defaultValue = "0")  int page,
            @RequestParam(defaultValue = "20") int size) {

        log.info("Preview — moduleTypeId: {}, session: {}, date: {}",
                request.getModuleTypeId(), request.getSessionId(), request.getSettlementDate());

        Pageable pageable = PageRequest.of(page, size);
        return ResponseEntity.ok(settlementService.previewSettlement(request, pageable));
    }

}