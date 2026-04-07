package co.ke.emtechhousee.emtr.Settlements.IMTS;

import co.ke.emtechhousee.emtr.Settlements.shared.dto.ImtReportRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

@Slf4j
@RestController
@RequestMapping("/api/v1/imt/report")
@RequiredArgsConstructor
@CrossOrigin
public class ImtReportController {

    private static final MediaType XLSX =
            MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final ImtSettlementService imtSettlementService;

    /**
     * POST /api/v1/imt/report/activity
     *
     * <p>Reads the raw IMT files for the given GL maintenance ID + date, writes individual
     * per-file XLSX reports to disk (in {@code reportDir} or the default directory), and
     * streams the primary activity workbook back to the caller as an Excel download.
     *
     * <p>Request body: {@link ImtReportRequest}
     * ({@code glMaintenanceId}, {@code reconDate}, {@code imtType}, {@code reportDir?})
     */
    @PostMapping("/activity")
    public ResponseEntity<byte[]> activityReport(@RequestBody ImtReportRequest request)
            throws IOException {
        log.info("POST /api/v1/imt/report/activity — glId={}, date={}, type={}",
                request.getGlMaintenanceId(), request.getReconDate(), request.getImtType());

        File report = imtSettlementService.generateActivityReport(request);
        return excelResponse(report);
    }

    /**
     * POST /api/v1/imt/report/monthly
     *
     * <p>Re-generates the monthly accumulated workbook for the year/month derived from
     * {@code reconDate}: reads the raw files, appends/updates that day's totals in the
     * workbook, writes it to disk, and streams the workbook back as an Excel download.
     *
     * <p>Request body: {@link ImtReportRequest}
     * ({@code glMaintenanceId}, {@code reconDate}, {@code imtType}, {@code reportDir?})
     */
    @PostMapping("/monthly")
    public ResponseEntity<byte[]> monthlyReport(@RequestBody ImtReportRequest request)
            throws IOException {
        log.info("POST /api/v1/imt/report/monthly — glId={}, date={}, type={}",
                request.getGlMaintenanceId(), request.getReconDate(), request.getImtType());

        File report = imtSettlementService.generateMonthlyReport(request);
        return excelResponse(report);
    }

    // ─────────────────────────────────────────────────────────────────────────

    private ResponseEntity<byte[]> excelResponse(File file) throws IOException {
        byte[] content = Files.readAllBytes(file.toPath());

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(XLSX);
        headers.setContentDisposition(
                ContentDisposition.attachment()
                        .filename(file.getName())
                        .build());
        headers.setContentLength(content.length);

        return ResponseEntity.ok().headers(headers).body(content);
    }
}
