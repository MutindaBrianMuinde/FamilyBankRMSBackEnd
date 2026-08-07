package co.ke.emtechhousee.emtr.Settlements.kra;

import co.ke.emtechhousee.emtr.Settlements.kra.enums.KraType;
import co.ke.emtechhousee.emtr.Settlements.kra.records.KraPostingFile;
import co.ke.emtechhousee.emtr.Settlements.kra.records.KraRequest;
import co.ke.emtechhousee.emtr.Utils.apiresponse.ApiResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Date;

@RestController
@RequestMapping("/api/v1/kra")
@RequiredArgsConstructor
@Slf4j
public class KraController {
    private final KraService kraService;
    private final KraExcelGenerator kraExcelGenerator;
    private final KraPdfGenerator kraPdfGenerator;

    @PostMapping("/settlement")
    public ResponseEntity<ApiResponse> kraSettlement(@RequestBody KraRequest kraRequest) {
     var kraSettlement=   kraService.settlement(kraRequest.glMaintenanceId(),kraRequest.reconDate(),kraRequest.startDate());
        return ResponseEntity.status(HttpStatus.CREATED).body(new ApiResponse<>(true,kraSettlement,201,"Success", LocalDateTime.now().toString()));
    }

    @PostMapping("/settlement/test")
    public ResponseEntity<ApiResponse> kraSettlementTest(@RequestBody KraRequest kraRequest) {
        var kraSettlement=   kraService.preprocessKraFiles(kraRequest.glMaintenanceId(),kraRequest.reconDate(),kraRequest.startDate());
        return ResponseEntity.status(HttpStatus.CREATED).body(new ApiResponse<>(true,kraSettlement,201,"Success", LocalDateTime.now().toString()));
    }

    @GetMapping("/summary")
    public ResponseEntity<ApiResponse> kraSummarry(@RequestParam Long glMaintenanceId,
                                                   @RequestParam
                                                   @DateTimeFormat(pattern = "yyyy-MM-dd")
                                                   Date settlementDate,
                                                   @RequestParam(required = false) KraType kraType,
                                                   @RequestParam(defaultValue = "10") int pageSize,
                                                   @RequestParam(defaultValue = "0") int pageNumber,
                                                   @RequestParam(defaultValue = "settlementDate") String SortBy) {
        var kraSmmary=kraService.generateKRApostingFile(glMaintenanceId,settlementDate,kraType);
        return ResponseEntity.status(HttpStatus.OK).body(new ApiResponse<>(true,kraSmmary,201,"Success", LocalDateTime.now().toString()));
    }




    @GetMapping("/posting-file/excel")
    public ResponseEntity<byte[]> downloadPostingExcel(
            @RequestParam Long glMaintenanceId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate targetDate
    ) throws Exception {

        Date reconDate = Date.from(targetDate.atStartOfDay(ZoneId.systemDefault()).toInstant());

        KraPostingFile postingFile = kraService.generateKRApostingFile(glMaintenanceId, reconDate,null);

        byte[] excelBytes = kraExcelGenerator.generate(postingFile, targetDate);

        String filename = "KRA_Posting_" + targetDate.format(DateTimeFormatter.ofPattern("ddMMyyyy")) + ".xlsx";

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(filename).build().toString())
                .contentType(MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .contentLength(excelBytes.length)
                .body(excelBytes);
    }
    @GetMapping("/get-kra-records")
    public ResponseEntity<ApiResponse> getKraRecords(
            @RequestParam Long glMaintenanceId,
            @RequestParam
            @DateTimeFormat(pattern = "yyyy-MM-dd")
            Date settlementDate,
            @RequestParam(required = false) KraType kraType,
            @RequestParam(defaultValue = "10") int pageSize,
            @RequestParam(defaultValue = "0") int pageNumber,
            @RequestParam(defaultValue = "settlementDate") String SortBy){

        var kra=kraService.getAllKraRecords(glMaintenanceId,settlementDate, kraType,PageRequest.of(pageNumber,pageSize));
        return ResponseEntity.status(HttpStatus.OK).body(new ApiResponse<>(true,kra,201,"Success", LocalDateTime.now().toString()));
    }

    @GetMapping("/posting-file/pdf")
    public ResponseEntity<byte[]> downloadPostingPdf(
            @RequestParam Long glMaintenanceId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate targetDate
    ) throws Exception {

        Date reconDate = Date.from(targetDate.atStartOfDay(ZoneId.systemDefault()).toInstant());
        KraPostingFile postingFile = kraService.generateKRApostingFile(glMaintenanceId, reconDate,null);
        byte[] pdfBytes = kraPdfGenerator.generate(postingFile, targetDate);

        String filename = "KRA_Posting_" + targetDate.format(DateTimeFormatter.ofPattern("ddMMyyyy")) + ".pdf";

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(filename).build().toString())
                .contentType(MediaType.APPLICATION_PDF)
                .contentLength(pdfBytes.length)
                .body(pdfBytes);
    }


}
