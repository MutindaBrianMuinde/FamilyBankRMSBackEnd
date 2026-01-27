package co.ke.emtechhousee.emtr.Utils.mailutil;

import org.springframework.stereotype.Service;

import java.util.List;

@Service
public interface MailService {
    void readInboxAndDownloadAttachments(long scheduledTime, List<String> fromEmails ,List<String> fileNames,String downloadDir) throws Exception;

}
