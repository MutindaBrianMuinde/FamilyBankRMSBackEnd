package co.ke.emtechhousee.emtr.Utils.mailutil;

import co.ke.emtechhousee.emtr.Utils.mailutil.records.MailConfigRequestDTO;
import co.ke.emtechhousee.emtr.Utils.mailutil.records.ScheduledTimeIntervalRequest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.LocalDate;

@Service
public interface MailService {
    void readInboxAndDownloadAttachments(long scheduledTime ) throws Exception;

}
