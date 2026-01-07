package co.ke.emtechhousee.emtr.Utils.mailutil.config;

import co.ke.emtechhousee.emtr.Utils.mailutil.MailConfigRepository;
import co.ke.emtechhousee.emtr.Utils.mailutil.MailService;
import com.google.api.client.googleapis.auth.oauth2.GoogleAuthorizationCodeFlow;
import com.google.api.client.googleapis.auth.oauth2.GoogleClientSecrets;
import com.google.api.client.googleapis.javanet.GoogleNetHttpTransport;
import com.google.api.client.json.jackson2.JacksonFactory;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;

import java.io.InputStreamReader;
@Configuration
@RequiredArgsConstructor
public class ProviderConfig {
    private final MailConfig mailConfig;
    private final MailConfigRepository mailConfigRepository;

    private static final String APPLICATION_NAME = "EMTR Gmail Service";
    private static final JacksonFactory JSON_FACTORY = JacksonFactory.getDefaultInstance();
    @Bean
    public GoogleClientSecrets googleClientSecrets() throws Exception {
        return GoogleClientSecrets.load(
                JSON_FACTORY,
                new InputStreamReader(new ClassPathResource(mailConfig.getSecretFileLocation()).getInputStream())
        );
    }

    @Bean
    public GoogleAuthorizationCodeFlow googleAuthorizationCodeFlow(GoogleClientSecrets clientSecrets) throws Exception {
        Boolean configurable=mailConfig.getConfigurable();
        return new GoogleAuthorizationCodeFlow.Builder(
                GoogleNetHttpTransport.newTrustedTransport(),
                JSON_FACTORY,
                clientSecrets,
                configurable?mailConfigRepository.findAll().getFirst().getScopes():mailConfig.getScopes()
        )
                .setDataStoreFactory(new com.google.api.client.util.store.FileDataStoreFactory(new java.io.File(configurable?mailConfigRepository.findAll().getFirst().getTokensDir():mailConfig.getTokensDir())))
                .setAccessType("offline")
                .build();
    }

}
