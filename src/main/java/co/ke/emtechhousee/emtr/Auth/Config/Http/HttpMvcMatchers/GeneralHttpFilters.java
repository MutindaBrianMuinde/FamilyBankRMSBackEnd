package co.ke.emtechhousee.emtr.Auth.Config.Http.HttpMvcMatchers;

import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;

public class GeneralHttpFilters extends AbstractHttpConfigurer<GeneralHttpFilters, HttpSecurity> {
    @Override
    public void init(HttpSecurity http) throws Exception {
//        http
//                .authorizeHttpRequests(auth -> auth
//                        .requestMatchers("/api/v1/subsidiary-config/**").permitAll()
//                        .requestMatchers("/api/v1/sftp-files/**").permitAll()
//                        .requestMatchers("/api/v1/file-configs/**").permitAll()
//                        .requestMatchers("/api/v1/gl-maintenance/**").permitAll()
//                        .requestMatchers("/api/v1/matching-configs/**").permitAll()
//                        .requestMatchers("/api/v1/matching-rule-configs/**").permitAll()
//                        .requestMatchers("/api/v1/module-type/**").permitAll()
//                        .requestMatchers("/api/v1/currencies/**").permitAll()
//                        .requestMatchers("/api/v1/api-attributes/**").permitAll()
//                        .requestMatchers("/api/v1/api-headers/**").permitAll()
//                        .requestMatchers("/api/v1/api-attributes/source-location/**").permitAll()
//                        .requestMatchers("/api/v1/api-headers/source-location/**").permitAll()
//                        .requestMatchers("/api/v1/source-locations/**").permitAll()
//                        .requestMatchers("/api/v1/columns/**").permitAll()
//                        .requestMatchers("/api/v1/matching-simulation/**").permitAll()
//                        .requestMatchers("api/v1/recon/**").permitAll()
//                        .requestMatchers("/api/v1/rollbacks/**").permitAll()
//                        .requestMatchers("/api/v1/recon-status-config/**").permitAll()
//                        .requestMatchers("/api/v1/variance-calculation/**").permitAll()
//                        .requestMatchers("/api/v1/gl-maintenance/e/search-pair-identifiers/**").permitAll()
//                        .requestMatchers("/api/v1/mail/**").permitAll()
//                        .requestMatchers("/oauth2/callback/google/**").permitAll()
//                        .requestMatchers("/api/v1/gl-maintenances/**").permitAll()
//                        .requestMatchers("/api/v1/analytics/**").permitAll()
//                        .requestMatchers("/actuator/**").permitAll()
//                        .requestMatchers("/api/httum-config/**").permitAll()
//                        .requestMatchers("/api/v1/httum/**").permitAll()
//                        .requestMatchers("/mail/**").permitAll()
//                        .requestMatchers("/api/v1/recon-management/**").permitAll()
//                        .requestMatchers("/api/v1/manual-execution/**").permitAll()
//                        .requestMatchers("/api/v1/recon/check-exists/**").permitAll()
//                        .requestMatchers("/api/v1/robot/**").permitAll()
//                                .requestMatchers("/api/v1/authentication/**").permitAll()

//                );
    }
}
