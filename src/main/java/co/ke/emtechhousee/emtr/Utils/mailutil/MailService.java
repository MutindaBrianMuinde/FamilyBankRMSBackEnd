package co.ke.emtechhousee.emtr.Utils.mailutil;

import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.DTOs.SourceLocationResponse;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public interface MailService {
    void readInboxAndDownloadAttachments(long scheduledTime, List<String> fromEmails ,List<String> fileNames,String downloadDir,String username,String password,String hostname,
                                         String port) throws Exception;

    SourceLocationResponse findConfigurationsByEmail(String email);

}
