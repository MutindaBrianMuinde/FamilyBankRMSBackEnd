package co.ke.emtechhousee.emtr.Utils.mailutil;

import co.ke.emtechhousee.emtr.StandardConfigs.ColumnConfigs.DTOs.ApiResponse;
import co.ke.emtechhousee.emtr.Utils.mailutil.records.MailConfigRequestDTO;
import co.ke.emtechhousee.emtr.Utils.mailutil.records.ScheduledTimeIntervalRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

@RestController
@RequestMapping("/api/v1/mail")
@RequiredArgsConstructor
public class MailControllerService {

    private final MailService mailService;
    @PostMapping("/download")
    public ResponseEntity<ApiResponse>  downloadAttachments(@RequestBody ScheduledTimeIntervalRequest scheduledTimeIntervalRequest) throws Exception {
        var dateTo=scheduledTimeIntervalRequest.dateTo()==null?LocalDate.now():scheduledTimeIntervalRequest.dateTo();
        long scheduledTimeInterval =
                ChronoUnit.MICROS.between(
                        scheduledTimeIntervalRequest.dateFrom().atStartOfDay(),
                        dateTo.atTime(22, 59, 59)
                );
        mailService.readInboxAndDownloadAttachments(scheduledTimeInterval,scheduledTimeIntervalRequest.fromEmails(),
                scheduledTimeIntervalRequest.fileNames(),scheduledTimeIntervalRequest.downloadDir());

        return ResponseEntity.status(HttpStatus.OK).body(new ApiResponse("Attachments downloaded to local folder!",null,null));
    }
}

