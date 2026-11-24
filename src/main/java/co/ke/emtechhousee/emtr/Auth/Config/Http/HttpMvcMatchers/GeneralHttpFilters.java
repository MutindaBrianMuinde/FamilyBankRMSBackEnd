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


//                                .requestMatchers("/api/v1/module-type/search/**").access(p.configPolicy("VIEW_"))

                                //Reconcialition
                                .requestMatchers("api/v1/recon/init").access(p.modulePolicy("INITIALIZE_RECONCILIATION"))
                                .requestMatchers("api/v1/recon/view").access(p.modulePolicy("VIEW_TRANSACTION", "id"))

                                // Manual Matching
                                .requestMatchers(HttpMethod.POST, "/api/v1/manual-execution/manual-match").access(p.modulePolicy("TRIGGER_MANUAL_MATCHING", "moduleTypeId"))
                                .requestMatchers(HttpMethod.POST, "/api/v1/manual-execution/manual-match/review").access(p.modulePolicy("APPROVE_MANUAL_MATCHING", "moduleTypeId"))
//                                .requestMatchers("api/v1/recon/").access(p.modulePolicy("CHECK_VARIANCE", "moduleTypeId"))
//                                .requestMatchers("api/v1/recon/").access(p.modulePolicy("VALIDATE_HTTUM", "moduleTypeId"))
//                                .requestMatchers("api/v1/recon/").access(p.modulePolicy("VERIFY_HTTUM", "moduleTypeId"))


                                 // Settlements  
                                .requestMatchers("/api/v1/settlements/process").access(p.modulePolicy("INITIALIZE_SETTLEMENT"))
                                .requestMatchers("/api/v1/settlements/posting-file").access(p.modulePolicy("DOWNLOAD_SETTLEMENTS_POSTING_FILE"))
                                .requestMatchers("/api/v1/settlements/activity-report").access(p.modulePolicy("DOWNLOAD_SETTLEMENTS_ACTIVITY_FILE"))
                                .requestMatchers("/api/v1/settlements/records").access(p.modulePolicy("VIEW_SETTLEMENTS_RECORDS"))
                                .requestMatchers("/api/v1/settlements/preview").access(p.modulePolicy("VIEW_SETTLEMENTS_RECORDS"))
                                .requestMatchers("/api/v1/settlements/search").access(p.modulePolicy("VIEW_SETTLEMENTS_RECORDS"))
                                .requestMatchers("/api/v1/settlements/transactions").access(p.modulePolicy("VIEW_SETTLEMENTS_RECORDS"))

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

                                    // GL MAINTENANCE
                                .requestMatchers(HttpMethod.POST, "/api/v1/gl-maintenance").access(p.configPolicy("CREATE_GL_MAINTENANCE"))
                                .requestMatchers(HttpMethod.PUT, "/api/v1/gl-maintenance/*").access(p.configPolicy("EDIT_GL_MAINTENANCE"))
                                .requestMatchers(HttpMethod.GET, "/api/v1/gl-maintenance/search").access(p.configPolicy("SEARCH_GL_MAINTENANCE"))
                                .requestMatchers(HttpMethod.GET, "/api/v1/gl-maintenance/paginated").access(p.configPolicy("VIEW_GL_MAINTENANCE"))
                                .requestMatchers(HttpMethod.GET, "/api/v1/gl-maintenance/download-template").access(p.configPolicy("EXPORT_GL_MAINTENANCE"))
                                .requestMatchers(HttpMethod.POST, "/api/v1/gl-maintenance/bulk-import").access(p.configPolicy("BULK_IMPORT_GL_MAINTENANCE"))
                                .requestMatchers(HttpMethod.POST, "/api/v1/gl-maintenance/approve/*").access(p.configPolicy("APPROVE_GL_MAINTENANCE"))
                                .requestMatchers(HttpMethod.POST, "/api/v1/gl-maintenance/reject/*").access(p.configPolicy("REJECT_GL_MAINTENANCE"))
                                .requestMatchers(HttpMethod.GET, "/api/v1/gl-maintenance/approval-status/*").access(p.configPolicy("FILTER_GL_MAINTENANCE"))
                                .requestMatchers(HttpMethod.GET, "/api/v1/gl-maintenance/status/*").access(p.configPolicy("FILTER_GL_MAINTENANCE"))
                                .requestMatchers(HttpMethod.GET, "/api/v1/gl-maintenance").access(p.configPolicy("VIEW_GL_MAINTENANCE"))
                                .requestMatchers(HttpMethod.GET, "/api/v1/gl-maintenance/*").access(p.configPolicy("VIEW_GL_MAINTENANCE"))
                                .requestMatchers(HttpMethod.DELETE, "/api/v1/gl-maintenance/*").access(p.configPolicy("DELETE_GL_MAINTENANCE"))
                                .requestMatchers(HttpMethod.POST, "/api/v1/gl-balances/manual/bulk-upload").access(p.configPolicy("CREATE_MANUAL_BALANCE"))
                                .requestMatchers(HttpMethod.GET, "/api/v1/gl-balances/manual/bulk-upload/template").access(p.configPolicy("CREATE_MANUAL_BALANCE"))
                                .requestMatchers(HttpMethod.POST, "/api/v1/gl-balances/manual/bulk-approve").access(p.configPolicy("APPROVE_MANUAL_BALANCE"))
                                .requestMatchers(HttpMethod.POST, "/api/v1/gl-balances/manual/bulk-reject").access(p.configPolicy("REJECT_MANUAL_BALANCE"))
                                .requestMatchers(HttpMethod.GET, "/api/v1/gl-balances/approval-status/*").access(p.configPolicy("VIEW_MANUAL_BALANCE"))
                                .requestMatchers(HttpMethod.POST, "/api/v1/gl-balances/manual").access(p.configPolicy("CREATE_MANUAL_BALANCE"))
                                .requestMatchers(HttpMethod.PUT, "/api/v1/gl-balances/*").access(p.configPolicy("EDIT_MANUAL_BALANCE"))
                                .requestMatchers(HttpMethod.GET, "/api/v1/gl-balances").access(p.configPolicy("VIEW_MANUAL_BALANCE"))
                                .requestMatchers(HttpMethod.GET, "/api/v1/gl-balances/*").access(p.configPolicy("VIEW_MANUAL_BALANCE"))
                                .requestMatchers(HttpMethod.DELETE, "/api/v1/gl-balances/*").access(p.configPolicy("DELETE_MANUAL_BALANCE"))
                                .requestMatchers(HttpMethod.POST, "/api/v1/gl-balances/approve/*").access(p.configPolicy("APPROVE_MANUAL_BALANCE"))
                                .requestMatchers(HttpMethod.POST, "/api/v1/gl-balances/reject/*").access(p.configPolicy("REJECT_MANUAL_BALANCE"))

                      // SETTLEMENT GL CONFIG Files
                        .requestMatchers(HttpMethod.POST, "/api/v1/settlement-gl-config").access(p.configPolicy("CREATE_SETTLEMENT_GL"))
                                .requestMatchers(HttpMethod.PUT, "/api/v1/settlement-gl-config/*").access(p.configPolicy("EDIT_SETTLEMENT_GL"))
                                .requestMatchers(HttpMethod.GET, "/api/v1/settlement-gl-config/*").access(p.configPolicy("VIEW_SETTLEMENT_GL_DETAILS"))
                                .requestMatchers(HttpMethod.DELETE, "/api/v1/settlement-gl-config/*").access(p.configPolicy("DELETE_SETTLEMENT_GL"))
                                .requestMatchers(HttpMethod.POST, "/api/v1/settlement-gl-config/approve/*").access(p.configPolicy("APPROVE_SETTLEMENT_GL"))
                                .requestMatchers(HttpMethod.POST, "/api/v1/settlement-gl-config/reject/*").access(p.configPolicy("REJECT_SETTLEMENT_GL"))
                                .requestMatchers(HttpMethod.GET, "/api/v1/settlement-gl-config").access(p.configPolicy("VIEW_SETTLEMENT_GL"))
                                .requestMatchers(HttpMethod.GET, "/api/v1/settlement-gl-config/by-approval-status").access(p.configPolicy("FILTER_SETTLEMENT_GL"))
                                .requestMatchers(HttpMethod.GET, "/api/v1/settlement-gl-config/by-status").access(p.configPolicy("FILTER_SETTLEMENT_GL"))

                        // RATES CONFIG (REST-ALIGNED)
                                .requestMatchers(HttpMethod.POST, "/api/v1/rates-config").access(p.configPolicy("CREATE_RATES_CONFIG"))
                                .requestMatchers(HttpMethod.PUT, "/api/v1/rates-config/*").access(p.configPolicy("EDIT_RATES_CONFIG"))
                                .requestMatchers(HttpMethod.GET, "/api/v1/rates-config/*").access(p.configPolicy("VIEW_RATES_CONFIG"))
                                .requestMatchers(HttpMethod.DELETE, "/api/v1/rates-config/*").access(p.configPolicy("DELETE_RATES_CONFIG"))
                                .requestMatchers(HttpMethod.GET, "/api/v1/rates-config").access(p.configPolicy("VIEW_RATES_CONFIG"))


//                                .requestMatchers("/api/v1/subsidiary-config/soft-delete/{id}").access(p.configPolicy("'APPROVE_SUBSIDIARY"))

                                //ROLL BACK
                                .requestMatchers("/api/v1/rollbacks/request").access(p.modulePolicy("CREATE_ROLLBACK"))
                                .requestMatchers("/api/v1/rollbacks/verify-rollbacks").access(p.modulePolicy("APPROVE_ROLLBACK"))
                                .requestMatchers("/api/v1/rollbacks/update-rollback").access(p.modulePolicy("EDIT_ROLLBACK"))
                                .requestMatchers("/api/v1/rollbacks/get-roll-backs-by-id").access(p.configPolicy("VIEW_ROLLBACK"))
                                .requestMatchers("/api/v1/rollbacks/process-rollback").access(p.configPolicy("APPROVE_ROLLBACK"))
                                .requestMatchers("/api/v1/rollbacks/get-all-roolbacks").access(p.configPolicy("VIEW_ROLLBACK"))


                               //Branch configurations

                                .requestMatchers(HttpMethod.POST,"/api/v1/branches").access(p.modulePolicy("CREATE_BRANCH_CONFIG"))
                                .requestMatchers(HttpMethod.PUT,"/api/v1/branches/{id}").access(p.configPolicy("EDIT_BRANCH_CONFIG"))
                                .requestMatchers(HttpMethod.GET,"/api/v1/branches").access(p.configPolicy("VIEW_BRANCH_CONFIG"))
                                .requestMatchers(HttpMethod.PUT,"/api/v1/branches/{id}/verify").access(p.configPolicy("APPROVE_BRANCH_CONFIG"))

                               // Float Branch Config
                                .requestMatchers(HttpMethod.POST,"/api/v1/float-recon/branch-config").access(p.configPolicy("CREATE_FLOAT_BRANCH_CONFIG"))
                                .requestMatchers(HttpMethod.PUT,"/api/v1/float-recon/branch-config/{id}").access(p.configPolicy("EDIT_FLOAT_BRANCH_CONFIG"))
                                .requestMatchers(HttpMethod.GET,"/api/v1/float-recon/branch-config").access(p.configPolicy("VIEW_FLOAT_BRANCH_CONFIG"))
                                .requestMatchers(HttpMethod.DELETE,"/api/v1/float-recon/branch-config/{id}").access(p.configPolicy("DELETE_FLOAT_BRANCH_CONFIG"))
                                .requestMatchers(HttpMethod.GET,"/api/v1/float-recon/records").access(p.configPolicy("VIEW_FLOAT_BRANCH_CONFIG"))
                                .requestMatchers(HttpMethod.GET,"/api/v1/float-recon/download").access(p.configPolicy("VIEW_FLOAT_BRANCH_CONFIG"))

                                // Recon mgt
                                .requestMatchers("api/v1/recon-management/recon-mgt-records").access(p.configPolicyAnyOf("VIEW_RECON_MANAGEMENT_RECORDS", "MANAGEMENT_REPORTS"))
                                .requestMatchers("api/v1/recon-management/recon-mgt-records/search").access(p.configPolicyAnyOf("VIEW_RECON_MANAGEMENT_RECORDS", "MANAGEMENT_REPORTS"))
                                .requestMatchers(HttpMethod.GET, "api/v1/recon-management/latest-successful-recon-date/initiation").access(p.modulePolicy("INITIALIZE_RECONCILIATION"))
                                .requestMatchers("api/v1/recon-management/latest-successful-recon-date").access(p.configPolicyAnyOf("VIEW_RECON_MANAGEMENT_RECORDS", "MANAGEMENT_REPORTS"))
                                .requestMatchers("api/v1/recon-management/latest-successful-recons").access(p.configPolicyAnyOf("VIEW_RECON_MANAGEMENT_RECORDS", "MANAGEMENT_REPORTS"))

                                // Management Reports
                                .requestMatchers("api/v1/management-reports/modules-by-initiation-status").access(p.configPolicy("MANAGEMENT_REPORTS"))
                                .requestMatchers("api/v1/management-reports/initiation-trend").access(p.configPolicy("MANAGEMENT_REPORTS"))
                                .requestMatchers("api/v1/management-reports/export").access(p.configPolicy("MANAGEMENT_REPORTS"))

                                // Summary
                                .requestMatchers(HttpMethod.GET, "api/v1/summary/config").access(p.configPolicy("VIEW_SUMMARY_CONFIGURATION"))
                                .requestMatchers(HttpMethod.POST, "api/v1/summary/config").access(p.configPolicy("CREATE_SUMMARY_CONFIGURATION"))
                                .requestMatchers(HttpMethod.GET, "/api/v1/module-export/gl/*").access(p.configPolicy("EXPORT_GL_MAINTENANCE"))
                                .requestMatchers(HttpMethod.POST, "/api/v1/module-export/gl/import").access(p.configPolicy("CREATE_GL_MAINTENANCE"))
                                .requestMatchers(HttpMethod.GET, "/api/v1/module-export/*").access(p.configPolicy("EXPORT_MODULE_TYPE"))
                                .requestMatchers(HttpMethod.POST, "/api/v1/module-export/import").access(p.configPolicy("EXPORT_MODULE_TYPE"))
                                .requestMatchers(HttpMethod.DELETE, "/api/v1/module-export/*/hard-delete").access(p.configPolicy("HARD_DELETE_MODULE_TYPE"))

                                // File Configs
                                .requestMatchers(HttpMethod.GET, "/api/v1/file-configs/module-type/*").access(p.configPolicy("VIEW_FILE_CONFIGURATION"))

                                // Status Config
                                .requestMatchers("/api/v1/recon-status-config").access(p.modulePolicy("CREATE_STATUS_CLASSIFICATION"))
                                .requestMatchers("/api/v1/recon-status-config/review").access(p.modulePolicy("REVIEW_STATUS_CLASSIFICATION"))
                                .requestMatchers("/api/v1/recon-status-config/all").access(p.configPolicy("VIEW_STATUS_CLASSIFICATION"))
                                .requestMatchers("/api/v1/recon-status-config/id/*").access(p.configPolicy("VIEW_STATUS_CLASSIFICATION"))
                                .requestMatchers("/api/v1/recon-status-config/fetch-by-module-type").access(p.configPolicy("VIEW_STATUS_CLASSIFICATION"))
                                .requestMatchers("/api/v1/recon-status-config/update").access(p.modulePolicy("EDIT_STATUS_CLASSIFICATION"))
                                .requestMatchers("/api/v1/recon-status-config/soft-delete").access(p.modulePolicy("DEACTIVATE_STATUS_CLASSIFICATION"))
                                .requestMatchers("/api/v1/recon-status-config/restore").access(p.modulePolicy("RESTORE_STATUS_CLASSIFICATION"))
                                .requestMatchers("/api/v1/recon-status-config/search").access(p.configPolicy("VIEW_STATUS_CLASSIFICATION"))
                                .requestMatchers("/api/v1/recon-status-config/permanent-delete").access(p.modulePolicy("DELETE_STATUS_CLASSIFICATION"))
                                .requestMatchers("/api/v1/sftp-files/download-file").access(p.configPolicy("DOWNLOAD_FILE_SOURCE"))
                                .requestMatchers("/api/v1/sftp-files/download-folder").access(p.configPolicy("DOWNLOAD_FILE_SOURCE"))

                                 // Global File Reader (GFR)
                                .requestMatchers(HttpMethod.GET,    "/api/v1/gfr").access(p.configPolicy("VIEW_GLOBAL_FILE_READER"))
                                .requestMatchers(HttpMethod.GET,    "/api/v1/gfr/*").access(p.configPolicy("VIEW_GLOBAL_FILE_READER"))
                                .requestMatchers(HttpMethod.POST,   "/api/v1/gfr/add").access(p.configPolicy("CREATE_GLOBAL_FILE_READER"))
                                .requestMatchers(HttpMethod.POST,   "/api/v1/gfr/preview").access(p.configPolicy("VIEW_GLOBAL_FILE_READER"))
                                .requestMatchers(HttpMethod.POST,   "/api/v1/gfr/preview/rrn").access(p.configPolicy("VIEW_GLOBAL_FILE_READER"))
                                .requestMatchers(HttpMethod.POST,   "/api/v1/gfr/preview/balance").access(p.configPolicy("VIEW_GLOBAL_FILE_READER"))
                                .requestMatchers(HttpMethod.PUT,    "/api/v1/gfr/update").access(p.configPolicy("EDIT_GLOBAL_FILE_READER"))
                                .requestMatchers(HttpMethod.DELETE, "/api/v1/gfr/*").access(p.configPolicy("DELETE_GLOBAL_FILE_READER"))
                                .requestMatchers(HttpMethod.POST,  "/api/v1/recon-branches/create").access(p.configPolicy("CREATE_RECON_BRANCH"))
                                .requestMatchers(HttpMethod.GET,  "/api/v1/recon-branches/all").access(p.configPolicy("READ_RECON_BRANCH"))
                                .requestMatchers(HttpMethod.GET,  "/api/v1/recon-branches/module-type/*").access(p.configPolicy("READ_RECON_BRANCH"))
                                .requestMatchers(HttpMethod.GET,  "/api/v1/recon-branches/*").access(p.configPolicy("READ_RECON_BRANCH"))
                                .requestMatchers(HttpMethod.PUT,  "/api/v1/recon-branches/{id}").access(p.configPolicy("UPDATE_RECON_BRANCH"))
                                .requestMatchers(HttpMethod.PATCH,  "/api/v1/recon-branches//{id}/gls").access(p.configPolicy("UPDATE_RECON_BRANCH"))
                                .requestMatchers(HttpMethod.DELETE,  "/api/v1/recon-branches/{id}").access(p.configPolicy("DELETE_RECON_BRANCH"))
                                .requestMatchers(HttpMethod.GET,  "/api/v1/recon-branches/template").access(p.configPolicy("CREATE_RECON_BRANCH"))
                                .requestMatchers(HttpMethod.POST,  "/api/v1/recon-branches/import").access(p.configPolicy("CREATE_RECON_BRANCH"))
                                .requestMatchers(HttpMethod.PATCH, "/api/v1/recon-branches/bulk-assign-gl").access(p.configPolicy("UPDATE_RECON_BRANCH"))



                                // AI Admin — knowledge-base ingest and status
                                // Requires the MANAGE_AI_KB permission to be assigned to the user's role.
                                .requestMatchers(HttpMethod.POST, "/api/v1/ai/admin/ingest").access(p.configPolicy("MANAGE_AI_KB"))
                                .requestMatchers(HttpMethod.GET,  "/api/v1/ai/admin/kb-status").access(p.configPolicy("MANAGE_AI_KB"))

                                // AI Configuration Layer (Phase 1.5) — runtime/index profiles, documents, audit, tuning
                                .requestMatchers("/api/v1/ai/admin/config/**").access(p.configPolicy("MANAGE_AI_KB"))

                                // AI Chat History — every authenticated user can manage their own conversations
                                .requestMatchers(HttpMethod.GET,    "/api/v1/ai/chat-history").authenticated()
                                .requestMatchers(HttpMethod.GET,    "/api/v1/ai/chat-history/**").authenticated()
                                .requestMatchers(HttpMethod.PATCH,  "/api/v1/ai/chat-history/**").authenticated()
                                .requestMatchers(HttpMethod.DELETE, "/api/v1/ai/chat-history/**").authenticated()
                                .requestMatchers(HttpMethod.POST,   "/api/v1/ai/chat-history/logout-cleanup").authenticated()

                                .anyRequest().authenticated()

                );
    }
}
