package co.ke.emtechhousee.emtr.Utils.mailutil;

import com.google.api.client.auth.oauth2.Credential;
import com.google.api.client.googleapis.auth.oauth2.GoogleAuthorizationCodeFlow;
import com.google.api.client.googleapis.auth.oauth2.GoogleClientSecrets;
import com.google.api.client.googleapis.auth.oauth2.GoogleTokenResponse;
import com.google.api.client.googleapis.javanet.GoogleNetHttpTransport;
import com.google.api.client.json.jackson2.JacksonFactory;
import com.google.api.services.gmail.Gmail;
import com.google.api.services.gmail.model.ListMessagesResponse;
import com.google.api.services.gmail.model.Message;
import com.google.api.services.gmail.model.MessagePart;
import com.google.api.services.gmail.model.MessagePartBody;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Base64;

@Service
public class MailServiceImpl implements MailService {

    private final GoogleAuthorizationCodeFlow flow;
    private final GoogleClientSecrets clientSecrets;

    @Value("${mail.download-directory}")
    private String downloadDir;

    private Credential credential;


    public MailServiceImpl(GoogleAuthorizationCodeFlow flow, GoogleClientSecrets clientSecrets) {
        this.flow = flow;
        this.clientSecrets = clientSecrets;
    }

    @Override
    public void resetCredential() {
        this.credential = null;
    }

    // Generate login URL
    @Override
    public String getAuthorizationUrl() {
        return flow.newAuthorizationUrl()
                .setRedirectUri(clientSecrets.getWeb().getRedirectUris().get(0)) // ✅ Use clientSecrets here
                .build();
    }

    // Handle redirect code
    @Override
    public void handleAuthorizationCode(String code) throws Exception {
        GoogleTokenResponse tokenResponse = flow.newTokenRequest(code)
                .setRedirectUri(clientSecrets.getWeb().getRedirectUris().get(0))
                .execute();

        credential = flow.createAndStoreCredential(tokenResponse, "user");
    }

    // Read inbox and download attachments
    @Override
    public void readInboxAndDownloadAttachments() throws Exception {
        if (credential == null) throw new RuntimeException("Not authorized yet");

        Gmail service = new Gmail.Builder(
                GoogleNetHttpTransport.newTrustedTransport(),
                JacksonFactory.getDefaultInstance(),
                credential
        ).setApplicationName("EMTR Gmail Service").build();

        ListMessagesResponse messagesResponse = service.users().messages().list("me")
                .setMaxResults(10L)
                .execute();

        if (messagesResponse.getMessages() == null) return;

        for (Message messageSummary : messagesResponse.getMessages()) {
            Message message = service.users().messages().get("me", messageSummary.getId()).execute();

            if (message.getPayload().getParts() != null) {
                for (MessagePart part : message.getPayload().getParts()) {
                    if (part.getFilename() != null && !part.getFilename().isEmpty()) {
                        String attachId = part.getBody().getAttachmentId();
                        MessagePartBody attachPart = service.users().messages()
                                .attachments()
                                .get("me", message.getId(), attachId)
                                .execute();

                        byte[] fileBytes = Base64.getUrlDecoder().decode(attachPart.getData());
                        Path path = Paths.get(downloadDir, part.getFilename());
                        Files.write(path, fileBytes);
                    }
                }
            }
        }
    }
}

