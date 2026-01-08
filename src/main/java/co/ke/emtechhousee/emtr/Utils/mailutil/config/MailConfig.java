package co.ke.emtechhousee.emtr.Utils.mailutil.config;

import com.google.api.client.json.jackson2.JacksonFactory;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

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


