package co.ke.emtechhousee.emtr.Settlements.controller;

import co.ke.emtechhousee.emtr.Settlements.dto.SettlementProcessRequest;
import co.ke.emtechhousee.emtr.Settlements.dto.SettlementTransactionsDTO;
import co.ke.emtechhousee.emtr.Settlements.service.SettlementService;
import co.ke.emtechhousee.emtr.Settlements.service.processors.pesalink.dtos.ReviewRow;
import co.ke.emtechhousee.emtr.Settlements.service.processors.pesalink.processors.CsvGenerator;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Models.ModuleSession;
import co.ke.emtechhousee.emtr.StandardConfigs.ModuleConfigurations.Repos.ModuleSessionRepository;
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

import java.lang.module.ResolutionException;
import java.util.List;

@Slf4j
@RestController
@RequestMapping("/api/v1/settlements")
@RequiredArgsConstructor
public class SettlementController {

    private final SettlementService settlementService;
    private final CsvGenerator csvGenerator;
    private final ModuleSessionRepository moduleSessionRepository;

    @PostMapping("/process")
    public ResponseEntity<SettlementProcessResponse> processSettlement(
            @RequestBody SettlementProcessRequest request) {

        log.info("Received settlement process request: moduleTypeId={}, date={}",
                request.getModuleTypeId(), request.getSettlementDate());

        SettlementProcessResponse response = settlementService.process(request);
        return ResponseEntity.ok(response);
    }


    
    @PostMapping("/posting-file")
    public ResponseEntity<byte[]> generatePostingFile(@RequestBody SettlementProcessRequest request) {

        byte[] file = settlementService.generatePostingFile(request);

        return ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=posting_file.xlsm")
                .header("Content-Type", "application/vnd.ms-excel.sheet.macroEnabled.12")
                .body(file);
    }

    @GetMapping("/transactions")
    public ResponseEntity<Page<SettlementTransactionsDTO>> getSettlements(
            @RequestParam(required = false) Long moduleTypeId,
            @RequestParam(required = false) Long sessionId,
            @RequestParam(required = false) String settlementDate,
            @RequestParam(defaultValue = "0")              int page,
            @RequestParam(defaultValue = "10")             int size,
            @RequestParam(defaultValue = "settlementDate") String sortBy,
            @RequestParam(defaultValue = "desc")           String direction) {

        SettlementProcessRequest request = new SettlementProcessRequest();
        request.setModuleTypeId(moduleTypeId);
        request.setSessionId(sessionId);
        request.setSettlementDate(settlementDate);

        Sort sort = direction.equalsIgnoreCase("asc")
                ? Sort.by(sortBy).ascending()
                : Sort.by(sortBy).descending();

        return ResponseEntity.ok(
                settlementService.fetchSettlementsPaged(request, PageRequest.of(page, size, sort)));
    }

    @PostMapping("/posting-file")
    public ResponseEntity<byte[]> generatePostingFile(@RequestBody SettlementProcessRequest request) {
        log.info("Posting file — moduleTypeId: {}, session: {}, date: {}",
                request.getModuleTypeId(), request.getSessionId(), request.getSettlementDate());

        Object result = settlementService.generatePostingFile(request);
        ModuleSession session = moduleSessionRepository.findById(request.getSessionId()).orElseThrow(() -> new ResolutionException("Session not found"));
        String sessionName =  session.getSessionName();

        if (result instanceof List<?> rows) {
            @SuppressWarnings("unchecked")
            byte[] csv = csvGenerator.generate((List<ReviewRow>) rows);
            String filename = "PESALINK_SETTLEMENT_"
                    + request.getSettlementDate() + "_"
                    + sessionName + ".csv";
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
}