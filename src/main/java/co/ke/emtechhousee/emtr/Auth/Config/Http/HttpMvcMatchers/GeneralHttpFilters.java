package co.ke.emtechhousee.emtr.Auth.Config.Http.HttpMvcMatchers;

import co.ke.emtechhousee.emtr.Auth.AuthenticationModule.contextbasedauthorization.matcher.PolicyMatchers;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.http.HttpMethod;

public class GeneralHttpFilters extends AbstractHttpConfigurer<GeneralHttpFilters, HttpSecurity> {
    private final PolicyMatchers p;

    public GeneralHttpFilters(PolicyMatchers p) {
        this.p = p;
    }

    @Override
    public void init(HttpSecurity http) throws Exception {
        http
                .authorizeHttpRequests(auth -> auth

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

                                //Reconcialition
                                .requestMatchers("api/v1/recon/init").access(p.modulePolicy("INITIALIZE_RECONCILIATION"))
                                .requestMatchers("api/v1/recon/view").access(p.modulePolicy("VIEW_TRANSACTION", "id"))
//                                .requestMatchers("api/v1/recon/").access(p.modulePolicy("CHECK_VARIANCE", "moduleTypeId"))
//                                .requestMatchers("api/v1/recon/").access(p.modulePolicy("VALIDATE_HTTUM", "moduleTypeId"))
//                                .requestMatchers("api/v1/recon/").access(p.modulePolicy("VERIFY_HTTUM", "moduleTypeId"))

                                // Subsidiary
                                .requestMatchers("/api/v1/subsidiary-config/create").access(p.configPolicy("CREATE_SUBSIDIARY"))
                                .requestMatchers("/api/v1/subsidiary-config/search").access(p.configPolicy("VIEW_SUBSIDIARY"))
                                .requestMatchers("/api/v1/subsidiary-config/getAll").access(p.configPolicy("VIEW_SUBSIDIARY"))
                                .requestMatchers("/api/v1/subsidiary-config/{id}").access(p.configPolicy("VIEW_SUBSIDIARY"))
                                .requestMatchers("/api/v1/subsidiary-config/soft-delete/{id}").access(p.configPolicy("DELETE_SUBSIDIARY"))
                                .requestMatchers("/api/v1/recon-status-config/**").access(p.configPolicy("CREATE_STATUS_CLASSIFICATION"))
//                                .requestMatchers("/api/v1/subsidiary-config/soft-delete/{id}").access(p.configPolicy("'APPROVE_SUBSIDIARY"))


                                // Recon mgt

                                .requestMatchers("api/v1/recon-management/recon-mgt-records").access(p.modulePolicy("VIEW_RECON_MANAGEMENT_RECORDS"))

                                // Summary
                                .requestMatchers(HttpMethod.GET, "api/v1/summary/config").access(p.modulePolicy("VIEW_SUMMARY_CONFIGURATION"))
                                .requestMatchers(HttpMethod.POST, "api/v1/summary/config").access(p.modulePolicy("CREATE_SUMMARY_CONFIGURATION"))

//                                .requestMatchers("/api/v1/rollbacks/**").access(p.configPolicy("CREATE_SUBSIDIARY"))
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
                                .anyRequest().authenticated()

                );
    }
}