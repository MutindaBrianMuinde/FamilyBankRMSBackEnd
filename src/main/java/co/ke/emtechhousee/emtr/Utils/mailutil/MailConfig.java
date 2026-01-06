package co.ke.emtechhousee.emtr.Utils.mailutil;

import com.google.api.client.googleapis.auth.oauth2.GoogleAuthorizationCodeFlow;
import com.google.api.client.googleapis.auth.oauth2.GoogleClientSecrets;
import com.google.api.client.googleapis.javanet.GoogleNetHttpTransport;
import com.google.api.client.json.jackson2.JacksonFactory;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;

import java.io.InputStreamReader;
import java.util.List;
@Configuration
@ConfigurationProperties(prefix = "mail")
@Getter
@Setter
public class MailConfig {

    private static final String APPLICATION_NAME = "EMTR Gmail Service";
    private static final JacksonFactory JSON_FACTORY = JacksonFactory.getDefaultInstance();

//    @Value("${mail.scopes}")
    private String scopes;

//    @Value("${mail.tokens-dir}")
    private String tokensDir;

//    @Value("${mail.filenames}")
    private List<String> fileNames;

//    @Value("${mail.intervals}")
    private int intervals;


    @Bean
    public GoogleClientSecrets googleClientSecrets() throws Exception {
        return GoogleClientSecrets.load(
                JSON_FACTORY,
                new InputStreamReader(new ClassPathResource("client7.json").getInputStream())
        );
    }

    @Bean
    public GoogleAuthorizationCodeFlow googleAuthorizationCodeFlow(GoogleClientSecrets clientSecrets) throws Exception {
        return new GoogleAuthorizationCodeFlow.Builder(
                GoogleNetHttpTransport.newTrustedTransport(),
                JSON_FACTORY,
                clientSecrets,
                List.of(scopes)
        )
                .setDataStoreFactory(new com.google.api.client.util.store.FileDataStoreFactory(new java.io.File(tokensDir)))
                .setAccessType("offline")
                .build();
    }
}


