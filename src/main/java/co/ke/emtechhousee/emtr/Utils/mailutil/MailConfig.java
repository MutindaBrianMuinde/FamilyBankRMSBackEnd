package co.ke.emtechhousee.emtr.Utils.mailutil;

import com.google.api.client.auth.oauth2.Credential;
import com.google.api.client.extensions.java6.auth.oauth2.AuthorizationCodeInstalledApp;
import com.google.api.client.extensions.jetty.auth.oauth2.LocalServerReceiver;
import com.google.api.client.googleapis.auth.oauth2.GoogleAuthorizationCodeFlow;
import com.google.api.client.googleapis.auth.oauth2.GoogleClientSecrets;
import com.google.api.client.googleapis.javanet.GoogleNetHttpTransport;
import com.google.api.client.http.javanet.NetHttpTransport;
import com.google.api.client.json.JsonFactory;
import com.google.api.client.json.jackson2.JacksonFactory;
import com.google.api.client.util.store.FileDataStoreFactory;
import com.google.api.services.gmail.Gmail;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.io.File;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.util.List;

@Configuration
public class MailConfig {

    private static final String APPLICATION_NAME = "EMTR Gmail Service";
    private static final JsonFactory JSON_FACTORY = JacksonFactory.getDefaultInstance();

    @Value("${mail.client-id}")
    private String clientId;

    @Value("${mail.client-secret}")
    private String clientSecret;

    @Value("${mail.redirect-uri}")
    private String redirectUri;

    @Value("${mail.scopes}")
    private List<String> scopes;

    @Value("${mail.tokens-dir}")
    private String tokensDir;

    /**
     * Create and configure the authorization flow
     */
    public GoogleAuthorizationCodeFlow getFlow() throws GeneralSecurityException, IOException {
        NetHttpTransport httpTransport = GoogleNetHttpTransport.newTrustedTransport();

        GoogleClientSecrets.Details details = new GoogleClientSecrets.Details()
                .setClientId(clientId)
                .setClientSecret(clientSecret)
                .setRedirectUris(List.of(redirectUri));

        GoogleClientSecrets clientSecrets = new GoogleClientSecrets()
                .setInstalled(details);

        return new GoogleAuthorizationCodeFlow.Builder(
                httpTransport,
                JSON_FACTORY,
                clientSecrets,
                scopes
        )
                .setDataStoreFactory(new FileDataStoreFactory(new File(tokensDir)))
                .setAccessType("offline")
                .setApprovalPrompt("force") // Force to get refresh token
                .build();
    }

    /**
     * Get credentials using the authorization flow
     */
    private Credential getCredentials() throws GeneralSecurityException, IOException {
        GoogleAuthorizationCodeFlow flow = getFlow();

        // Port should match your redirect URI
        LocalServerReceiver receiver = new LocalServerReceiver.Builder()
                .setPort(8888)
                .build();

        return new AuthorizationCodeInstalledApp(flow, receiver).authorize("user");
    }

    /**
     * Create Gmail service bean
     */
    @Bean
    public Gmail gmailService() throws GeneralSecurityException, IOException {
        NetHttpTransport httpTransport = GoogleNetHttpTransport.newTrustedTransport();

        return new Gmail.Builder(httpTransport, JSON_FACTORY, getCredentials())
                .setApplicationName(APPLICATION_NAME)
                .build();
    }
}