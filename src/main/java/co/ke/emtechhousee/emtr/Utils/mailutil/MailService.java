package co.ke.emtechhousee.emtr.Utils.mailutil;

import org.springframework.stereotype.Service;

@Service
public interface MailService {
    void resetCredential();

    String getAuthorizationUrl();
    void handleAuthorizationCode(String code) throws Exception;
    void readInboxAndDownloadAttachments() throws Exception;
}
