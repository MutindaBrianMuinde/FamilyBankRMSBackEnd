package co.ke.emtechhousee.emtr.Auth.Config.Http.HttpMvcMatchers;

import co.ke.emtechhousee.emtr.Auth.AuthenticationModule.contextbasedauthorization.matcher.PolicyMatchers;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;

public class GeneralHttpFilters extends AbstractHttpConfigurer<GeneralHttpFilters, HttpSecurity> {
    private final PolicyMatchers p;

    public GeneralHttpFilters(PolicyMatchers p) {
        this.p = p;
    }

    @Override
    public void init(HttpSecurity http) throws Exception {
        http
                .authorizeHttpRequests(auth -> auth

//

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

                                .requestMatchers("/api/v1/rollbacks/request").access(p.modulePolicy("CREATE_ROLLBACK"))
                                .requestMatchers("/api/v1/rollbacks/verify-rollbacks").access(p.configPolicy("APPROVE_ROLLBACK"))
                                .requestMatchers("/api/v1/rollbacks/update-rollback").access(p.configPolicy("EDIT_ROLLBACK"))
                                .requestMatchers("/api/v1/rollbacks/get-roll-backs-by-id").access(p.configPolicy("VIEW_ROLLBACK"))
                                .requestMatchers("/api/v1/rollbacks/process-rollback").access(p.configPolicy("APPROVE_ROLLBACK"))
                                .requestMatchers("/api/v1/rollbacks/get-all-roolbacks").access(p.configPolicy("VIEW_ROLLBACK"))

                                .anyRequest().authenticated()

                );
    }
}