package co.ke.emtechhousee.emtr.Utils.mailutil;

import org.springframework.stereotype.Service;

@Service
public interface MailService {
    String getAuthorizationUrl(); // returns Google OAuth URL for login
    void handleAuthorizationCode(String code) throws Exception; // exchange code for token
    void readInboxAndDownloadAttachments() throws Exception;
}
