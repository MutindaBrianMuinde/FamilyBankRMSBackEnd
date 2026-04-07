package co.ke.emtechhousee.emtr.Auth.Config.Http.HttpMvcMatchers;

import co.ke.emtechhousee.emtr.Auth.AuthenticationModule.contextbasedauthorization.matcher.PolicyMatchers;
import org.springframework.http.HttpMethod;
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

                                //Reconcialition
                                .requestMatchers("api/v1/recon/init").access(p.modulePolicy("INITIALIZE_RECONCILIATION"))
                                .requestMatchers("api/v1/recon/view").access(p.modulePolicy("VIEW_TRANSACTION", "id"))
//                                .requestMatchers("api/v1/recon/").access(p.modulePolicy("CHECK_VARIANCE", "moduleTypeId"))
//                                .requestMatchers("api/v1/recon/").access(p.modulePolicy("VALIDATE_HTTUM", "moduleTypeId"))
//                                .requestMatchers("api/v1/recon/").access(p.modulePolicy("VERIFY_HTTUM", "moduleTypeId"))


                                 // Settlements  
                                .requestMatchers("/api/v1/settlements/process").access(p.modulePolicy("INITIALIZE_SETTLEMENT"))
                                .requestMatchers("/api/v1/settlements/posting-file").access(p.modulePolicy("DOWNLOAD_SETTLEMENTS_POSTING_FILE"))

                                // Variance Check
                                .requestMatchers("/api/v1/variance-calculation").access(p.modulePolicy("CHECK_VARIANCE"))
                                .requestMatchers("/api/v1/variance-calculation/fetch-by-date").access(p.modulePolicy("FETCH_VARIANCE_CHECKS"))
                                .requestMatchers("/api/v1/variance-calculation/all").access(p.modulePolicy("FETCH_VARIANCE_CHECKS"))

                                // Subsidiary
                                .requestMatchers("/api/v1/subsidiary-config/create").access(p.configPolicy("CREATE_SUBSIDIARY"))
                                .requestMatchers("/api/v1/subsidiary-config/search").access(p.configPolicy("VIEW_SUBSIDIARY"))
                                .requestMatchers("/api/v1/subsidiary-config/getAll").access(p.configPolicy("VIEW_SUBSIDIARY"))
                                .requestMatchers("/api/v1/subsidiary-config/{id}").access(p.configPolicy("VIEW_SUBSIDIARY"))
                                .requestMatchers("/api/v1/subsidiary-config/soft-delete/{id}").access(p.configPolicy("DELETE_SUBSIDIARY"))
                                .requestMatchers("/api/v1/recon-status-config/**").access(p.configPolicy("CREATE_STATUS_CLASSIFICATION"))

                        // GL MAINTENANCE

                                  // CREATE
                                .requestMatchers(HttpMethod.POST, "/api/v1/gl-maintenance")
                                .access(p.configPolicy("CREATE_GL_MAINTENANCE"))

                                 // UPDATE
                                .requestMatchers(HttpMethod.PUT, "/api/v1/gl-maintenance/*")
                                .access(p.configPolicy("EDIT_GL_MAINTENANCE"))

                                // SEARCH
                                .requestMatchers(HttpMethod.GET, "/api/v1/gl-maintenance/search")
                                .access(p.configPolicy("SEARCH_GL_MAINTENANCE"))

                                // PAGINATED
                                .requestMatchers(HttpMethod.GET, "/api/v1/gl-maintenance/paginated")
                                .access(p.configPolicy("VIEW_GL_MAINTENANCE"))

                                // DOWNLOAD TEMPLATE
                                .requestMatchers(HttpMethod.GET, "/api/v1/gl-maintenance/download-template")
                                .access(p.configPolicy("EXPORT_GL_MAINTENANCE"))

                                 // BULK IMPORT
                                .requestMatchers(HttpMethod.POST, "/api/v1/gl-maintenance/bulk-import")
                                .access(p.configPolicy("BULK_IMPORT_GL_MAINTENANCE"))

                                 // APPROVE
                                .requestMatchers(HttpMethod.POST, "/api/v1/gl-maintenance/approve/*")
                                .access(p.configPolicy("APPROVE_GL_MAINTENANCE"))

                                 // REJECT
                                .requestMatchers(HttpMethod.POST, "/api/v1/gl-maintenance/reject/*")
                                .access(p.configPolicy("REJECT_GL_MAINTENANCE"))

                                  // FILTERS
                                .requestMatchers(HttpMethod.GET, "/api/v1/gl-maintenance/approval-status/*")
                                .access(p.configPolicy("FILTER_GL_MAINTENANCE"))

                                .requestMatchers(HttpMethod.GET, "/api/v1/gl-maintenance/status/*")
                                .access(p.configPolicy("FILTER_GL_MAINTENANCE"))

                                  // GET ALL
                                .requestMatchers(HttpMethod.GET, "/api/v1/gl-maintenance")
                                .access(p.configPolicy("VIEW_GL_MAINTENANCE"))

                                // GET BY ID
                                .requestMatchers(HttpMethod.GET, "/api/v1/gl-maintenance/*")
                                .access(p.configPolicy("VIEW_GL_MAINTENANCE"))

                                // DELETE
                                .requestMatchers(HttpMethod.DELETE, "/api/v1/gl-maintenance/*")
                                .access(p.configPolicy("DELETE_GL_MAINTENANCE"))

                                .requestMatchers(HttpMethod.POST, "/api/v1/gl-balances/manual")
                                .access(p.configPolicy("CREATE_MANUAL_BALANCE"))

                                .requestMatchers(HttpMethod.PUT, "/api/v1/gl-balances/*")
                                .access(p.configPolicy("EDIT_MANUAL_BALANCE"))

                                .requestMatchers(HttpMethod.GET, "/api/v1/gl-balances")
                                .access(p.configPolicy("VIEW_MANUAL_BALANCE"))

                                .requestMatchers(HttpMethod.GET, "/api/v1/gl-balances/*")
                                .access(p.configPolicy("VIEW_MANUAL_BALANCE"))

                                .requestMatchers(HttpMethod.DELETE, "/api/v1/gl-balances/*")
                                .access(p.configPolicy("DELETE_MANUAL_BALANCE"))

                                .requestMatchers(HttpMethod.POST, "/api/v1/gl-balances/approve/*")
                                .access(p.configPolicy("APPROVE_MANUAL_BALANCE"))

                                .requestMatchers(HttpMethod.POST, "/api/v1/gl-balances/reject/*")
                                .access(p.configPolicy("REJECT_MANUAL_BALANCE"))

                      // SETTLEMENT GL CONFIG

                                // CREATE
                                .requestMatchers(HttpMethod.POST, "/api/v1/settlement-gl-config")
                                .access(p.configPolicy("CREATE_SETTLEMENT_GL"))

                                // UPDATE
                                .requestMatchers(HttpMethod.PUT, "/api/v1/settlement-gl-config/*")
                                .access(p.configPolicy("EDIT_SETTLEMENT_GL"))

                                    // GET BY ID
                                .requestMatchers(HttpMethod.GET, "/api/v1/settlement-gl-config/*")
                                .access(p.configPolicy("VIEW_SETTLEMENT_GL_DETAILS"))

                                // DELETE
                                .requestMatchers(HttpMethod.DELETE, "/api/v1/settlement-gl-config/*")
                                .access(p.configPolicy("DELETE_SETTLEMENT_GL"))

                                // APPROVE
                                .requestMatchers(HttpMethod.POST, "/api/v1/settlement-gl-config/approve/*")
                                .access(p.configPolicy("APPROVE_SETTLEMENT_GL"))

                                // REJECT
                                .requestMatchers(HttpMethod.POST, "/api/v1/settlement-gl-config/reject/*")
                                .access(p.configPolicy("REJECT_SETTLEMENT_GL"))

                                // GET ALL (PAGINATION + SEARCH)
                                .requestMatchers(HttpMethod.GET, "/api/v1/settlement-gl-config")
                                .access(p.configPolicy("VIEW_SETTLEMENT_GL"))

                                    // FILTER BY APPROVAL STATUS
                                .requestMatchers(HttpMethod.GET, "/api/v1/settlement-gl-config/by-approval-status")
                                .access(p.configPolicy("FILTER_SETTLEMENT_GL"))

                                    // FILTER BY STATUS
                                .requestMatchers(HttpMethod.GET, "/api/v1/settlement-gl-config/by-status")
                                .access(p.configPolicy("FILTER_SETTLEMENT_GL"))

                        // RATES CONFIG (REST-ALIGNED)

                                    // CREATE
                                .requestMatchers(HttpMethod.POST, "/api/v1/rates-config")
                                .access(p.configPolicy("CREATE_RATES_CONFIG"))

                                    // UPDATE
                                .requestMatchers(HttpMethod.PUT, "/api/v1/rates-config/*")
                                .access(p.configPolicy("EDIT_RATES_CONFIG"))

                                    // GET BY ID
                                .requestMatchers(HttpMethod.GET, "/api/v1/rates-config/*")
                                .access(p.configPolicy("VIEW_RATES_CONFIG"))

                                    // DELETE
                                .requestMatchers(HttpMethod.DELETE, "/api/v1/rates-config/*")
                                .access(p.configPolicy("DELETE_RATES_CONFIG"))

                                    // GET ALL (PAGINATION + SEARCH)
                                .requestMatchers(HttpMethod.GET, "/api/v1/rates-config")
                                .access(p.configPolicy("VIEW_RATES_CONFIG"))


//                                .requestMatchers("/api/v1/subsidiary-config/soft-delete/{id}").access(p.configPolicy("'APPROVE_SUBSIDIARY"))

                                .requestMatchers("/api/v1/rollbacks/request").access(p.modulePolicy("CREATE_ROLLBACK"))
                                .requestMatchers("/api/v1/rollbacks/verify-rollbacks").access(p.configPolicy("APPROVE_ROLLBACK"))
                                .requestMatchers("/api/v1/rollbacks/update-rollback").access(p.configPolicy("EDIT_ROLLBACK"))
                                .requestMatchers("/api/v1/rollbacks/get-roll-backs-by-id").access(p.configPolicy("VIEW_ROLLBACK"))
                                .requestMatchers("/api/v1/rollbacks/process-rollback").access(p.configPolicy("APPROVE_ROLLBACK"))
                                .requestMatchers("/api/v1/rollbacks/get-all-roolbacks").access(p.configPolicy("VIEW_ROLLBACK"))


                               //Branch configurations

                                .requestMatchers(HttpMethod.POST,"/api/v1/branches").access(p.modulePolicy("CREATE_BRANCH_CONFIG"))
                                .requestMatchers(HttpMethod.PUT,"/api/v1/branches/{id}").access(p.configPolicy("EDIT_BRANCH_CONFIG"))
                                .requestMatchers(HttpMethod.GET,"/api/v1/branches").access(p.configPolicy("VIEW_BRANCH_CONFIG"))
                                .requestMatchers(HttpMethod.PUT,"/api/v1/branches/{id}/verify").access(p.configPolicy("APPROVE_BRANCH_CONFIG"))







                                // Recon mgt

                                .requestMatchers("api/v1/recon-management/recon-mgt-records").access(p.configPolicy("VIEW_RECON_MANAGEMENT_RECORDS"))

                                // Summary
                                .requestMatchers(HttpMethod.GET, "api/v1/summary/config").access(p.configPolicy("VIEW_SUMMARY_CONFIGURATION"))
                                .requestMatchers(HttpMethod.POST, "api/v1/summary/config").access(p.configPolicy("CREATE_SUMMARY_CONFIGURATION"))
                                // Status Config
                                .requestMatchers("/api/v1/recon-status-config").access(p.modulePolicy("CREATE_STATUS_CLASSIFICATION"))
                                .requestMatchers("/api/v1/recon-status-config/all").access(p.configPolicy("VIEW_STATUS_CLASSIFICATION"))
                                .requestMatchers("/api/v1/recon-status-config/fetch-by-module-type").access(p.configPolicy("VIEW_STATUS_CLASSIFICATION"))
                                .requestMatchers("/api/v1/recon-status-config/update").access(p.modulePolicy("EDIT_STATUS_CLASSIFICATION"))
                                .requestMatchers("/api/v1/recon-status-config/soft-delete").access(p.modulePolicy("DEACTIVATE_STATUS_CLASSIFICATION"))
                                .requestMatchers("/api/v1/recon-status-config/restore").access(p.modulePolicy("RESTORE_STATUS_CLASSIFICATION"))
                                .requestMatchers("/api/v1/recon-status-config/search").access(p.configPolicy("VIEW_STATUS_CLASSIFICATION"))
                                .requestMatchers("/api/v1/recon-status-config/permanent-delete").access(p.modulePolicy("DELETE_STATUS_CLASSIFICATION"))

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
                                // IMT settlement — called from IMTReaderRunner via RestTemplate
                                .requestMatchers(HttpMethod.POST, "/api/v1/imt/settle/**").permitAll()
                                // IMT reports — Excel download endpoints
                                .requestMatchers(HttpMethod.POST, "/api/v1/imt/report/**").permitAll()

                                .anyRequest().authenticated()

                );
    }
}
