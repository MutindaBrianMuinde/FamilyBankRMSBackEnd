package co.ke.emtechhousee.emtr.Settlements.shared.controller;


import co.ke.emtechhousee.emtr.Settlements.shared.dto.PostingFileResult;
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
import java.text.ParseException;
import java.util.LinkedHashMap;
import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/api/v1/settlements")
@RequiredArgsConstructor
public class SettlementController {

    private final SettlementService          settlementService;
    private final VisaSettlementService      visaSettlementService;
    private final VisaSettlementReportService visaSettlementReportService;
    private final ModuleTypeRepo             moduleTypeRepo;

    // ── ReconType router ──────────────────────────────────────────────────────

    private boolean isVisa(Long moduleTypeId) {
        return moduleTypeRepo.findById(moduleTypeId)
                .map(mt -> ReconType.VISASETTLEMENTS.equals(mt.getReconType()))
                .orElse(false);
    }

    // ── POST /process ─────────────────────────────────────────────────────────

    @PostMapping("/process")
    public ResponseEntity<?> processSettlement(@RequestBody SettlementProcessRequest request) throws ParseException {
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

        if (result instanceof PostingFileResult pfr) {
            return ResponseEntity.ok()
                    .header(HttpHeaders.CONTENT_DISPOSITION,
                            "attachment; filename=\"" + pfr.filename() + "\"")
                    .header("Content-Type", pfr.contentType())
                    .contentLength(pfr.bytes().length)
                    .body(pfr.bytes());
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
        Object records = settlementService.getSettlementRecords(request, pageable);

        Map<String, Object> responseMap = new LinkedHashMap<>();
        if (records instanceof Page<?> pageRecords) {
            responseMap.put("content", pageRecords.getContent());
            responseMap.put("page", pageRecords.getNumber());
            responseMap.put("size", pageRecords.getSize());
            responseMap.put("totalElements", pageRecords.getTotalElements());
            responseMap.put("totalPages", pageRecords.getTotalPages());
        } else {
            responseMap.put("content", records);
        }

        return ResponseEntity.ok(responseMap);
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


    @PostMapping("/activity-report")
    public ResponseEntity<byte[]> generateActivityReport(
            @RequestBody SettlementProcessRequest request) {
        log.info("Activity report — moduleTypeId: {}, date: {}",
                request.getModuleTypeId(), request.getSettlementDate());

        Object result = settlementService.generateMonthlyReport(request);

        byte[] file = (byte[]) result;
        String filename = "activity_report_" + request.getSettlementDate() + ".xlsx";
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .contentLength(file.length)
                .body(file);
    }

    @PostMapping("/participant-file")
    public ResponseEntity<byte[]> generateParticipantFile(
            @RequestBody SettlementProcessRequest request,
            @RequestParam String picCode) {

        byte[] fileBytes = settlementService.generatePostingFileForParticipant(request, picCode);

        String filename = "settlement_pic_" + picCode + "_" + request.getSettlementDate() + ".xlsx";

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(fileBytes);
    }

}
