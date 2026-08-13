package co.ke.emtechhousee.emtr.notificationengine.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.util.ArrayList;
import java.util.List;
@Configuration
@Getter
@Setter
@ConfigurationProperties(prefix = "bank")
public class BankProperties {

    private String termsConditionsUrl;
    private String privacyUrl;
    private List<String> supportEmails = new ArrayList<>();
    private String linkedinProfile;
    private List<String> listExtensions = new ArrayList<>();

}