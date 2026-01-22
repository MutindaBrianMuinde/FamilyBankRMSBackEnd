package co.ke.emtechhousee.emtr.Utils.mailutil;

import org.springframework.stereotype.Service;

@Service
public interface MailService {
    void readInboxAndDownloadAttachments(long scheduledTime ) throws Exception;

}
