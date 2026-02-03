package co.ke.emtechhousee.emtr.Utils.mailutil;

import co.ke.emtechhousee.emtr.StandardConfigs.ColumnConfigs.DTOs.ApiResponse;
import co.ke.emtechhousee.emtr.Utils.mailutil.config.MailConfig;
import co.ke.emtechhousee.emtr.Utils.mailutil.records.ScheduledTimeIntervalRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

@RestController
@RequestMapping("/api/v1/mail")
@RequiredArgsConstructor
public class MailControllerService {
    private final MailConfig mailConfig;


    private final MailService mailService;
    @PostMapping("/download")
    public ResponseEntity<ApiResponse>  downloadAttachments(@RequestBody ScheduledTimeIntervalRequest scheduledTimeIntervalRequest) throws Exception {
        var dateTo=scheduledTimeIntervalRequest.dateTo()==null?LocalDate.now():scheduledTimeIntervalRequest.dateTo();
        long scheduledTimeInterval =
                ChronoUnit.SECONDS.between(
                        scheduledTimeIntervalRequest.dateFrom().atStartOfDay(),
                        dateTo.atTime(23, 59, 59)
                );
      var configs=  mailService.findConfigurationsByEmail(scheduledTimeIntervalRequest.email());
        mailService.readInboxAndDownloadAttachments(scheduledTimeInterval,configs.getFromEmails(),
                configs.getFileNames(),mailConfig.getDownloadDirectory(),configs.getUsername(),configs.getPassword(),configs.getHostname(),configs.getPort().toString());

        return ResponseEntity.status(HttpStatus.OK).body(new ApiResponse("Attachments downloaded to local folder!",null,null));
    }
}

