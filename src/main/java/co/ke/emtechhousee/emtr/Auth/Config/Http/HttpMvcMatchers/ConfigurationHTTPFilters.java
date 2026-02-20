package co.ke.emtechhousee.emtr.Auth.Config.Http.HttpMvcMatchers;

import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;

public class ConfigurationHTTPFilters extends AbstractHttpConfigurer<ConfigurationHTTPFilters, HttpSecurity> {
    @Override
    public void init(HttpSecurity http) throws Exception {
//        http
//                .authorizeHttpRequests(auth -> auth
//                        //RECON FILES MANAGEMENT
//                        .requestMatchers("/api/v1/file-management/all-by-date", "/api/v1/file-management/all-by-date-and-recon-type").hasAnyAuthority("VIEW_FILE_RECORDS")
//                        .requestMatchers("/api/v1/file-management/download-file", "/api/v1/file-management/batch-file-download").hasAnyAuthority("DOWNLOAD_FILE")
//
//                        //RECON FILES CONFIG
//                        .requestMatchers("/api/v1/recon-file-config/add").hasAuthority("ADD_FILE_CONFIG")
//                        .requestMatchers("/api/v1/recon-file-config/all", "/api/v1/recon-file-config/{id}").hasAuthority(
//                                "VIEW_FILE_CONFIG")
//                        .requestMatchers("/api/v1/recon-file-config/update/{id}").hasAuthority("UPDATE_FILE_CONFIG")
//                        .requestMatchers("/api/v1/recon-file-config/{id}").hasAuthority("DELETE_FILE_CONFIG")
//
//                        //RECON BALANCES
//                        .requestMatchers("/api/v1/recon-balances/all-balances", "/api/v1/recon-balances/recon-type").hasAnyAuthority("VIEW_RECON_CONFIG_BALANCES", "VIEW_RECON_BALANCES")
//
//                        //RECON FILES CONFIG
//                        .requestMatchers("/api/v1/recon-management/recon-management-records-by-recon-type","/api/v1/recon-management/recon-management-records-by-recon-type/paginated", "/api/v1/recon-management/recon-management-records-by-recon-date").hasAnyAuthority("VIEW_RECON_MANAGEMENT")
//                );
    }
}
