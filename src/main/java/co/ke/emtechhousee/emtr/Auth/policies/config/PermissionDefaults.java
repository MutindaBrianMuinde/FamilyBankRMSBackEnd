package co.ke.emtechhousee.emtr.Auth.policies.config;

import co.ke.emtechhousee.emtr.Auth.policies.entities.Permissions;
import co.ke.emtechhousee.emtr.Auth.policies.enums.PERMISSION_CATEGORY;

import java.util.List;
public class PermissionDefaults {

    public static List<Permissions> getPermissions() {

        return List.of(

                // SUBSIDIARY
                new Permissions(null,"CREATE_SUBSIDIARY","Create subsidiary",PERMISSION_CATEGORY.CONFIG,"SUBSIDIARY"),
                new Permissions(null,"EDIT_SUBSIDIARY","Edit subsidiary",PERMISSION_CATEGORY.CONFIG,"SUBSIDIARY"),
                new Permissions(null,"VIEW_SUBSIDIARY","View subsidiary",PERMISSION_CATEGORY.CONFIG,"SUBSIDIARY"),
                new Permissions(null,"DELETE_SUBSIDIARY","Delete subsidiary",PERMISSION_CATEGORY.CONFIG,"SUBSIDIARY"),
                new Permissions(null,"APPROVE_SUBSIDIARY","Approve subsidiary",PERMISSION_CATEGORY.CONFIG,"SUBSIDIARY"),

                // CURRENCY
                new Permissions(null,"CREATE_CURRENCY","Create currency",PERMISSION_CATEGORY.CONFIG,"CURRENCY"),
                new Permissions(null,"EDIT_CURRENCY","Edit currency",PERMISSION_CATEGORY.CONFIG,"CURRENCY"),
                new Permissions(null,"VIEW_CURRENCY","View currency",PERMISSION_CATEGORY.CONFIG,"CURRENCY"),
                new Permissions(null,"DELETE_CURRENCY","Delete currency",PERMISSION_CATEGORY.CONFIG,"CURRENCY"),
                new Permissions(null,"APPROVE_CURRENCY","Approve currency",PERMISSION_CATEGORY.CONFIG,"CURRENCY"),

                // MODULE TYPE
                new Permissions(null,"CREATE_MODULE_TYPE","Create module type",PERMISSION_CATEGORY.CONFIG,"MODULE_TYPE"),
                new Permissions(null,"EDIT_MODULE_TYPE","Edit module type",PERMISSION_CATEGORY.CONFIG,"MODULE_TYPE"),
                new Permissions(null,"VIEW_MODULE_TYPE","View module type",PERMISSION_CATEGORY.CONFIG,"MODULE_TYPE"),
                new Permissions(null,"DELETE_MODULE_TYPE","Delete module type",PERMISSION_CATEGORY.CONFIG,"MODULE_TYPE"),
                new Permissions(null,"APPROVE_MODULE_TYPE","Approve module type",PERMISSION_CATEGORY.CONFIG,"MODULE_TYPE"),
                new Permissions(null,"EXPORT_MODULE_TYPE","Export module type",PERMISSION_CATEGORY.CONFIG,"MODULE_TYPE"),
                new Permissions(null,"HARD_DELETE_MODULE_TYPE","Hard delete module type",PERMISSION_CATEGORY.CONFIG,"MODULE_TYPE"),

                // GL MAINTENANCE
                new Permissions(null,"CREATE_GL_MAINTENANCE","Create GL maintenance",PERMISSION_CATEGORY.CONFIG,"GL_MAINTENANCE"),
                new Permissions(null,"EDIT_GL_MAINTENANCE","Edit GL maintenance",PERMISSION_CATEGORY.CONFIG,"GL_MAINTENANCE"),
                new Permissions(null,"VIEW_GL_MAINTENANCE","View GL maintenance",PERMISSION_CATEGORY.CONFIG,"GL_MAINTENANCE"),
                new Permissions(null,"DELETE_GL_MAINTENANCE","Delete GL maintenance",PERMISSION_CATEGORY.CONFIG,"GL_MAINTENANCE"),
                new Permissions(null,"APPROVE_GL_MAINTENANCE","Approve GL maintenance",PERMISSION_CATEGORY.CONFIG,"GL_MAINTENANCE"),
                new Permissions(null,"REJECT_GL_MAINTENANCE","Reject GL maintenance",PERMISSION_CATEGORY.CONFIG,"GL_MAINTENANCE"),
                new Permissions(null,"SEARCH_GL_MAINTENANCE","Search GL maintenance",PERMISSION_CATEGORY.CONFIG,"GL_MAINTENANCE"),
                new Permissions(null,"FILTER_GL_MAINTENANCE","Filter GL maintenance",PERMISSION_CATEGORY.CONFIG,"GL_MAINTENANCE"),
                new Permissions(null,"EXPORT_GL_MAINTENANCE","Download/export GL maintenance",PERMISSION_CATEGORY.CONFIG,"GL_MAINTENANCE"),
                new Permissions(null,"BULK_IMPORT_GL_MAINTENANCE","Bulk import GL maintenance",PERMISSION_CATEGORY.CONFIG,"GL_MAINTENANCE"),

                // MANUAL BALANCES
                new Permissions(null,"CREATE_MANUAL_BALANCE","Create manual balance",PERMISSION_CATEGORY.CONFIG,"MANUAL_BALANCE"),
                new Permissions(null,"EDIT_MANUAL_BALANCE","Edit manual balance",PERMISSION_CATEGORY.CONFIG,"MANUAL_BALANCE"),
                new Permissions(null,"VIEW_MANUAL_BALANCE","View manual balance",PERMISSION_CATEGORY.CONFIG,"MANUAL_BALANCE"),
                new Permissions(null,"DELETE_MANUAL_BALANCE","Delete manual balance",PERMISSION_CATEGORY.CONFIG,"MANUAL_BALANCE"),
                new Permissions(null,"APPROVE_MANUAL_BALANCE","Approve manual balance",PERMISSION_CATEGORY.CONFIG,"MANUAL_BALANCE"),
                new Permissions(null,"REJECT_MANUAL_BALANCE","Reject manual balance",PERMISSION_CATEGORY.CONFIG,"MANUAL_BALANCE"),

                // FILE CONFIGURATION
                new Permissions(null,"CREATE_FILE_CONFIGURATION","Create file configuration",PERMISSION_CATEGORY.CONFIG,"FILE_CONFIGURATION"),
                new Permissions(null,"EDIT_FILE_CONFIGURATION","Edit file configuration",PERMISSION_CATEGORY.CONFIG,"FILE_CONFIGURATION"),
                new Permissions(null,"VIEW_FILE_CONFIGURATION","View file configuration",PERMISSION_CATEGORY.CONFIG,"FILE_CONFIGURATION"),
                new Permissions(null,"DELETE_FILE_CONFIGURATION","Delete file configuration",PERMISSION_CATEGORY.CONFIG,"FILE_CONFIGURATION"),
                new Permissions(null,"APPROVE_FILE_CONFIGURATION","Approve file configuration",PERMISSION_CATEGORY.CONFIG,"FILE_CONFIGURATION"),

                // FILE SOURCE
                new Permissions(null,"CREATE_FILE_SOURCE","Create file source",PERMISSION_CATEGORY.CONFIG,"FILE_SOURCE"),
                new Permissions(null,"EDIT_FILE_SOURCE","Edit file source",PERMISSION_CATEGORY.CONFIG,"FILE_SOURCE"),
                new Permissions(null,"VIEW_FILE_SOURCE","View file source",PERMISSION_CATEGORY.CONFIG,"FILE_SOURCE"),
                new Permissions(null,"DELETE_FILE_SOURCE","Delete file source",PERMISSION_CATEGORY.CONFIG,"FILE_SOURCE"),
                new Permissions(null,"APPROVE_FILE_SOURCE","Approve file source",PERMISSION_CATEGORY.CONFIG,"FILE_SOURCE"),

                // MATCHING CONFIGURATION
                new Permissions(null,"CREATE_MATCHING_CONFIGURATION","Create matching configuration",PERMISSION_CATEGORY.CONFIG,"MATCHING_CONFIGURATION"),
                new Permissions(null,"EDIT_MATCHING_CONFIGURATION","Edit matching configuration",PERMISSION_CATEGORY.CONFIG,"MATCHING_CONFIGURATION"),
                new Permissions(null,"VIEW_MATCHING_CONFIGURATION","View matching configuration",PERMISSION_CATEGORY.CONFIG,"MATCHING_CONFIGURATION"),
                new Permissions(null,"DELETE_MATCHING_CONFIGURATION","Delete matching configuration",PERMISSION_CATEGORY.CONFIG,"MATCHING_CONFIGURATION"),
                new Permissions(null,"APPROVE_MATCHING_CONFIGURATION","Approve matching configuration",PERMISSION_CATEGORY.CONFIG,"MATCHING_CONFIGURATION"),

                // STATUS CLASSIFICATION
                new Permissions(null,"CREATE_STATUS_CLASSIFICATION","Create status classification",PERMISSION_CATEGORY.MODULE,"STATUS_CLASSIFICATION"),
                new Permissions(null,"EDIT_STATUS_CLASSIFICATION","Edit status classification",PERMISSION_CATEGORY.MODULE,"STATUS_CLASSIFICATION"),
                new Permissions(null,"VIEW_STATUS_CLASSIFICATION","View status classification",PERMISSION_CATEGORY.CONFIG,"STATUS_CLASSIFICATION"),
                new Permissions(null,"DELETE_STATUS_CLASSIFICATION","Delete status classification",PERMISSION_CATEGORY.MODULE,"STATUS_CLASSIFICATION"),
                new Permissions(null,"DEACTIVATE_STATUS_CLASSIFICATION","Soft delete status classification",PERMISSION_CATEGORY.MODULE,"STATUS_CLASSIFICATION"),
                new Permissions(null,"RESTORE_STATUS_CLASSIFICATION","Restore status classification",PERMISSION_CATEGORY.MODULE,"STATUS_CLASSIFICATION"),
                new Permissions(null,"REVIEW_STATUS_CLASSIFICATION","Review status classification",PERMISSION_CATEGORY.MODULE,"STATUS_CLASSIFICATION"),

                // GLOBAL FILE READER
                new Permissions(null,"CREATE_GLOBAL_FILE_READER","Create global file reader",PERMISSION_CATEGORY.CONFIG,"GLOBAL_FILE_READER"),
                new Permissions(null,"EDIT_GLOBAL_FILE_READER","Edit global file reader",PERMISSION_CATEGORY.CONFIG,"GLOBAL_FILE_READER"),
                new Permissions(null,"VIEW_GLOBAL_FILE_READER","View global file reader",PERMISSION_CATEGORY.CONFIG,"GLOBAL_FILE_READER"),
                new Permissions(null,"DELETE_GLOBAL_FILE_READER","Delete global file reader",PERMISSION_CATEGORY.CONFIG,"GLOBAL_FILE_READER"),
                new Permissions(null,"APPROVE_GLOBAL_FILE_READER","Approve global file reader",PERMISSION_CATEGORY.CONFIG,"GLOBAL_FILE_READER"),

                // HTTUM CONFIG
                new Permissions(null,"CREATE_HTTUM_CONFIGURATION","Create HTTUM configuration",PERMISSION_CATEGORY.CONFIG,"HTTUM_CONFIGURATION"),
                new Permissions(null,"EDIT_HTTUM_CONFIGURATION","Edit HTTUM configuration",PERMISSION_CATEGORY.CONFIG,"HTTUM_CONFIGURATION"),
                new Permissions(null,"VIEW_HTTUM_CONFIGURATION","View HTTUM configuration",PERMISSION_CATEGORY.CONFIG,"HTTUM_CONFIGURATION"),
                new Permissions(null,"DELETE_HTTUM_CONFIGURATION","Delete HTTUM configuration",PERMISSION_CATEGORY.CONFIG,"HTTUM_CONFIGURATION"),
                new Permissions(null,"APPROVE_HTTUM_CONFIGURATION","Approve HTTUM configuration",PERMISSION_CATEGORY.CONFIG,"HTTUM_CONFIGURATION"),

                // POLICY
                new Permissions(null,"CREATE_POLICY","Create policy",PERMISSION_CATEGORY.CONFIG,"POLICY"),
                new Permissions(null,"EDIT_POLICY","Edit policy",PERMISSION_CATEGORY.CONFIG,"POLICY"),
                new Permissions(null,"VIEW_POLICY","View policy",PERMISSION_CATEGORY.CONFIG,"POLICY"),
                new Permissions(null,"DELETE_POLICY","Delete policy",PERMISSION_CATEGORY.CONFIG,"POLICY"),
                new Permissions(null,"APPROVE_POLICY","Approve policy",PERMISSION_CATEGORY.CONFIG,"POLICY"),

                // ROLE
                new Permissions(null,"CREATE_ROLE","Create role",PERMISSION_CATEGORY.CONFIG,"ROLE"),
                new Permissions(null,"EDIT_ROLE","Edit role",PERMISSION_CATEGORY.CONFIG,"ROLE"),
                new Permissions(null,"VIEW_ROLE","View role",PERMISSION_CATEGORY.CONFIG,"ROLE"),
                new Permissions(null,"DELETE_ROLE","Delete role",PERMISSION_CATEGORY.CONFIG,"ROLE"),
                new Permissions(null,"APPROVE_ROLE","Approve role",PERMISSION_CATEGORY.CONFIG,"ROLE"),

                // USER
                new Permissions(null,"CREATE_USER","Create user",PERMISSION_CATEGORY.CONFIG,"USER"),
                new Permissions(null,"UPDATE_USER_ROLE","Update user's Role",PERMISSION_CATEGORY.CONFIG,"USER"),
                new Permissions(null,"EDIT_USER","Edit user",PERMISSION_CATEGORY.CONFIG,"USER"),
                new Permissions(null,"VIEW_USER","View user",PERMISSION_CATEGORY.CONFIG,"USER"),
                new Permissions(null,"DELETE_USER","Delete user",PERMISSION_CATEGORY.CONFIG,"USER"),
                new Permissions(null,"LOCK_USER_ACCOUNT","Lock user account",PERMISSION_CATEGORY.CONFIG,"USER"),
                new Permissions(null,"FORCE_RESET_USER_PASSWORD","Force reset user password",PERMISSION_CATEGORY.CONFIG,"USER"),
                new Permissions(null,"KILL_USER_SESSION","Kill user session",PERMISSION_CATEGORY.CONFIG,"USER"),
                new Permissions(null,"VIEW_SYSTEM_HEALTH","View system health",PERMISSION_CATEGORY.CONFIG,"SYSTEM"),
                new Permissions(null,"ONBOARD_EXCEPTION","Onboard exception",PERMISSION_CATEGORY.CONFIG,"EXCEPTION"),
                new Permissions(null,"APPROVE_USER","Approve user",PERMISSION_CATEGORY.CONFIG,"USER"),

                // ENGINE CONTEXT
                new Permissions(null,"CREATE_ENGINE_CONTEXT","Create engine context",PERMISSION_CATEGORY.CONFIG,"ENGINE_CONTEXT"),
                new Permissions(null,"EDIT_ENGINE_CONTEXT","Edit engine context",PERMISSION_CATEGORY.CONFIG,"ENGINE_CONTEXT"),
                new Permissions(null,"VIEW_ENGINE_CONTEXT","View engine context",PERMISSION_CATEGORY.CONFIG,"ENGINE_CONTEXT"),
                new Permissions(null,"DELETE_ENGINE_CONTEXT","Delete engine context",PERMISSION_CATEGORY.CONFIG,"ENGINE_CONTEXT"),
                new Permissions(null,"APPROVE_ENGINE_CONTEXT","Approve engine context",PERMISSION_CATEGORY.CONFIG,"ENGINE_CONTEXT"),

                // MODULE
                new Permissions(null,"CREATE_SUMMARY_CONFIGURATION","Create summary configuration", PERMISSION_CATEGORY.MODULE,"SUMMARY_CONFIGURATION"),
                new Permissions(null,"EDIT_SUMMARY_CONFIGURATION","Edit summary configuration",PERMISSION_CATEGORY.MODULE,"SUMMARY_CONFIGURATION"),
                new Permissions(null,"VIEW_SUMMARY_CONFIGURATION","View summary configuration",PERMISSION_CATEGORY.MODULE,"SUMMARY_CONFIGURATION"),
                new Permissions(null,"DELETE_SUMMARY_CONFIGURATION","Delete summary configuration",PERMISSION_CATEGORY.MODULE,"SUMMARY_CONFIGURATION"),

                new Permissions(null,"INITIALIZE_RECONCILIATION","Initialize reconciliation",PERMISSION_CATEGORY.MODULE,"RECONCILIATION"),
                new Permissions(null,"DOWNLOAD_SUMMARY","Download summary",PERMISSION_CATEGORY.MODULE,"RECONCILIATION"),

                // SETTLEMENTS
                new Permissions(null,"INITIALIZE_SETTLEMENT","Initialize settlements", PERMISSION_CATEGORY.MODULE, "SETTLEMENTS"),
                new Permissions(null,"DOWNLOAD_SETTLEMENTS_POSTING_FILE","Download settlements posting file",PERMISSION_CATEGORY.MODULE, "SETTLEMENTS"),
                new Permissions(null,"DOWNLOAD_SETTLEMENTS_ACTIVITY_FILE","Download settlements activity file",PERMISSION_CATEGORY.MODULE, "SETTLEMENTS"),
                new Permissions(null, "VIEW_SETTLEMENTS_RECORDS", "See all settlement records", PERMISSION_CATEGORY.MODULE, "SETTLEMENTS"),

                new Permissions(null,"CHECK_VARIANCE","Check variance",PERMISSION_CATEGORY.MODULE,"VARIANCE CHECK"),
                new Permissions(null,"FETCH_VARIANCE_CHECKS","Fetch variance checks",PERMISSION_CATEGORY.MODULE,"VARIANCE CHECK"),

                new Permissions(null,"VALIDATE_HTTUM","Validate HTTUM",PERMISSION_CATEGORY.MODULE,"HTTUM"),
                new Permissions(null,"VERIFY_HTTUM","Verify HTTUM",PERMISSION_CATEGORY.MODULE,"HTTUM"),
                new Permissions(null,"POST_HTTUM","Post HTTUM",PERMISSION_CATEGORY.MODULE,"HTTUM"),
                new Permissions(null,"APPROVE_HTTUM","Approve HTTUM",PERMISSION_CATEGORY.MODULE,"HTTUM"),

                new Permissions(null,"TRIGGER_MANUAL_MATCHING","Trigger manual matching",PERMISSION_CATEGORY.MODULE,"MANUAL_MATCHING"),
                new Permissions(null,"EDIT_MANUAL_MATCHING","Edit manual matching",PERMISSION_CATEGORY.MODULE,"MANUAL_MATCHING"),
                new Permissions(null,"VIEW_MANUAL_MATCHING","View manual matching",PERMISSION_CATEGORY.MODULE,"MANUAL_MATCHING"),
                new Permissions(null,"DELETE_MANUAL_MATCHING","Delete manual matching",PERMISSION_CATEGORY.MODULE,"MANUAL_MATCHING"),
                new Permissions(null,"APPROVE_MANUAL_MATCHING","Approve manual matching",PERMISSION_CATEGORY.MODULE,"MANUAL_MATCHING"),

                new Permissions(null,"VIEW_RECON_MANAGEMENT_RECORDS","View recon management records",PERMISSION_CATEGORY.MODULE,"RECON_RECORDS"),

                new Permissions(null,"MANAGEMENT_REPORTS","View management reports",PERMISSION_CATEGORY.CONFIG,"MANAGEMENT_REPORTS"),

                new Permissions(null,"CREATE_ROLLBACK","Create rollback",PERMISSION_CATEGORY.MODULE,"ROLLBACK"),
                new Permissions(null,"VIEW_ROLLBACK","View rollback",PERMISSION_CATEGORY.MODULE,"ROLLBACK"),
                new Permissions(null,"EDIT_ROLLBACK","Edit rollback",PERMISSION_CATEGORY.MODULE,"ROLLBACK"),
                new Permissions(null,"APPROVE_ROLLBACK","Approve rollback",PERMISSION_CATEGORY.MODULE,"ROLLBACK"),

                new Permissions(null,"GENERATE_REPORT","Generate report",PERMISSION_CATEGORY.MODULE,"REPORTS"),
                new Permissions(null,"VIEW_AUDIT_TRAIL","View audit trail",PERMISSION_CATEGORY.MODULE,"AUDIT"),

                // SETTLEMENT GL CONFIG
                new Permissions(null,"CREATE_SETTLEMENT_GL","Create settlement GL config",PERMISSION_CATEGORY.CONFIG,"SETTLEMENT_GL"),
                new Permissions(null,"EDIT_SETTLEMENT_GL","Edit settlement GL config",PERMISSION_CATEGORY.CONFIG,"SETTLEMENT_GL"),
                new Permissions(null,"VIEW_SETTLEMENT_GL","View settlement GL config",PERMISSION_CATEGORY.CONFIG,"SETTLEMENT_GL"),
                new Permissions(null,"DELETE_SETTLEMENT_GL","Delete settlement GL config",PERMISSION_CATEGORY.CONFIG,"SETTLEMENT_GL"),
                new Permissions(null,"APPROVE_SETTLEMENT_GL","Approve settlement GL config",PERMISSION_CATEGORY.CONFIG,"SETTLEMENT_GL"),
                new Permissions(null,"REJECT_SETTLEMENT_GL","Reject settlement GL config",PERMISSION_CATEGORY.CONFIG,"SETTLEMENT_GL"),


                new Permissions(null,"VIEW_SETTLEMENT_GL_DETAILS","View settlement GL config details",PERMISSION_CATEGORY.CONFIG,"SETTLEMENT_GL"),
                new Permissions(null,"SEARCH_SETTLEMENT_GL","Search settlement GL config",PERMISSION_CATEGORY.CONFIG,"SETTLEMENT_GL"),
                new Permissions(null,"FILTER_SETTLEMENT_GL","Filter settlement GL config",PERMISSION_CATEGORY.CONFIG,"SETTLEMENT_GL"),
                new Permissions(null,"EXPORT_SETTLEMENT_GL","Export settlement GL config",PERMISSION_CATEGORY.CONFIG,"SETTLEMENT_GL"),
                new Permissions(null,"AUDIT_SETTLEMENT_GL","View audit logs for settlement GL",PERMISSION_CATEGORY.CONFIG,"SETTLEMENT_GL"),

                // RATES CONFIG
                new Permissions(null,"CREATE_RATES_CONFIG","Create rates config",PERMISSION_CATEGORY.CONFIG,"RATES_CONFIG"),
                new Permissions(null,"EDIT_RATES_CONFIG","Edit rates config",PERMISSION_CATEGORY.CONFIG,"RATES_CONFIG"),
                new Permissions(null,"VIEW_RATES_CONFIG","View rates config",PERMISSION_CATEGORY.CONFIG,"RATES_CONFIG"),
                new Permissions(null,"DELETE_RATES_CONFIG","Delete rates config",PERMISSION_CATEGORY.CONFIG,"RATES_CONFIG"),

                // BRANCH CONFIG
                new Permissions(null,"CREATE_BRANCH_CONFIG","Create branch config",PERMISSION_CATEGORY.CONFIG,"BRANCH_CONFIG"),
                new Permissions(null,"EDIT_BRANCH_CONFIG","Edit branch config",PERMISSION_CATEGORY.CONFIG,"BRANCH_CONFIG"),
                new Permissions(null,"VIEW_BRANCH_CONFIG","View branch config",PERMISSION_CATEGORY.CONFIG,"BRANCH_CONFIG"),
                new Permissions(null,"APPROVE_BRANCH_CONFIG","Delete branch config",PERMISSION_CATEGORY.CONFIG,"BRANCH_CONFIG"),

                // FLOAT BRANCH CONFIG
                new Permissions(null,"CREATE_FLOAT_BRANCH_CONFIG","Create float branch config",PERMISSION_CATEGORY.CONFIG,"FLOAT_BRANCH_CONFIG"),
                new Permissions(null,"EDIT_FLOAT_BRANCH_CONFIG","Edit float branch config",PERMISSION_CATEGORY.CONFIG,"FLOAT_BRANCH_CONFIG"),
                new Permissions(null,"VIEW_FLOAT_BRANCH_CONFIG","View float branch config",PERMISSION_CATEGORY.CONFIG,"FLOAT_BRANCH_CONFIG"),
                new Permissions(null,"DELETE_FLOAT_BRANCH_CONFIG","Delete float branch config",PERMISSION_CATEGORY.CONFIG,"FLOAT_BRANCH_CONFIG"),

                // RATE MAINTENANCE PERMISSIONS
                new Permissions(null, "CREATE_RATE_MAINTANANCE", "Create rate maintenance", PERMISSION_CATEGORY.CONFIG, "RATE_MAINTANANCE"),
                new Permissions(null, "EDIT_RATE_MAINTANANCE", "Edit rate maintenance", PERMISSION_CATEGORY.CONFIG, "RATE_MAINTANANCE"),
                new Permissions(null, "VIEW_RATE_MAINTANANCE", "View rate maintenance", PERMISSION_CATEGORY.CONFIG, "RATE_MAINTANANCE"),
                new Permissions(null, "DELETE_RATE_MAINTANANCE", "Delete rate maintenance", PERMISSION_CATEGORY.CONFIG, "RATE_MAINTANANCE"),
                new Permissions(null, "APPROVE_RATE_MAINTANANCE", "Approve rate maintenance", PERMISSION_CATEGORY.CONFIG, "RATE_MAINTANANCE"),
                new Permissions(null, "REJECT_RATE_MAINTANANCE", "Reject rate maintenance", PERMISSION_CATEGORY.CONFIG, "RATE_MAINTANANCE"),


                // SFTP
                new Permissions(null,"DOWNLOAD_FILE_SOURCE","Download file source through SFTP",PERMISSION_CATEGORY.CONFIG,"SFTP"),

                // Recon Branches
                new Permissions(null, "CREATE_RECON_BRANCH", "Create Recon branches", PERMISSION_CATEGORY.CONFIG, "BRANCH_CONFIG"),
                new Permissions(null, "READ_RECON_BRANCH", "Read Recon branches", PERMISSION_CATEGORY.CONFIG, "BRANCH_CONFIG"),
                new Permissions(null, "UPDATE_RECON_BRANCH", "Update econ branches", PERMISSION_CATEGORY.CONFIG, "BRANCH_CONFIG"),
                new Permissions(null, "DELETE_RECON_BRANCH", "Delete Recon branches", PERMISSION_CATEGORY.CONFIG, "BRANCH_CONFIG"),

                // RAG
                new Permissions(null, "MANAGE_AI_KB", "Manage AI Knowledge Base Ingestion and Status", PERMISSION_CATEGORY.CONFIG, "RAG"),
                new Permissions(null, "MANAGE_AI_DASHBOARDS", "Manage AI Dashboards", PERMISSION_CATEGORY.CONFIG, "RAG")
        );
    }
}
