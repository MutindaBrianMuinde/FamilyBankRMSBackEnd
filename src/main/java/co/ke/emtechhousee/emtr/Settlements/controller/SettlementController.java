package co.ke.emtechhousee.emtr.Settlements.controller;

import co.ke.emtechhousee.emtr.Settlements.dto.SettlementProcessRequest;
import co.ke.emtechhousee.emtr.Settlements.dto.SettlementProcessResponse;
import co.ke.emtechhousee.emtr.Settlements.dto.SettlementTransactionsDTO;
import co.ke.emtechhousee.emtr.Settlements.service.SettlementService;
import co.ke.emtechhousee.emtr.Settlements.model.Settlements;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;


@Slf4j
@RestController
@RequestMapping("/api/v1/settlements")
@RequiredArgsConstructor
public class SettlementController {

    private final SettlementService settlementService;

    @PostMapping("/process")
    public ResponseEntity<SettlementProcessResponse> processSettlement(
            @RequestBody SettlementProcessRequest request) {

        log.info("Received settlement process request: moduleTypeId={}, date={}",
                request.getModuleTypeId(), request.getSettlementDate());

        SettlementProcessResponse response = settlementService.process(request);
        return ResponseEntity.ok(response);
    }


    // @PostMapping("/posting-file")
    // public ResponseEntity<byte[]> generatePostingFile(@RequestBody SettlementProcessRequest request) {
           
    //     byte[] file = settlementService.generatePostingFile(request);

    //     return ResponseEntity.ok()
    //             .header("Content-Disposition", "attachment; filename=posting_file.xlsx")
    //             .header("Content-Type", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
    //             .body(file);
    // }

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
            @RequestParam(required = false) String settlementDate,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "settlementDate") String sortBy,
            @RequestParam(defaultValue = "desc") String direction
    ) {

        SettlementProcessRequest request = new SettlementProcessRequest();
        request.setModuleTypeId(moduleTypeId);
        request.setSettlementDate(settlementDate);

        Sort sort = direction.equalsIgnoreCase("asc")
                ? Sort.by(sortBy).ascending()
                : Sort.by(sortBy).descending();

        Pageable pageable = PageRequest.of(page, size, sort);

        Page<SettlementTransactionsDTO> result =
                settlementService.fetchSettlementsPaged(request, pageable);

        return ResponseEntity.ok(result);
    }
}