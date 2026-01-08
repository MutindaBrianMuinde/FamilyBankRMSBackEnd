package co.ke.emtechhousee.emtr.Utils.mailutil.config;

import co.ke.emtechhousee.emtr.Utils.mailutil.MailConfigRepository;
import com.google.api.client.googleapis.auth.oauth2.GoogleAuthorizationCodeFlow;
import com.google.api.client.googleapis.auth.oauth2.GoogleClientSecrets;
import com.google.api.client.googleapis.javanet.GoogleNetHttpTransport;
import com.google.api.client.json.jackson2.JacksonFactory;
import lombok.Getter;
import lombok.Setter;
import org.springframework.beans.factory.annotation.Value;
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
    private List<String> scopes;

    //    @Value("${mail.tokens-dir}")
    private String tokensDir;

    //    @Value("${mail.filenames}")
    private List<String> fileNames;

    //    @Value("${mail.intervals}")
    private int intervals;

//    @Value("${mail.configurable}")

    private Boolean configurable;

    private String downloadDirectory;

    private String secretFileLocation;

    private String imapHost;
    private Integer imapPort = 993; // Default IMAP SSL port
    private String imapUsername;
    private String imapPassword;
    private Boolean useImap = false;


}


