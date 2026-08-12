package co.ke.emtechhousee.emtr.notificationengine.enums;

import co.ke.emtechhousee.emtr.notificationengine.NotificationEntity;
import co.ke.emtechhousee.emtr.notificationengine.config.BankProperties;

import java.time.format.DateTimeFormatter;
import java.util.Map;

public enum NotificationType {


    LOGIN_OTP {
        @Override
        public String getSubject() {
            return "Family Bank Recon Master - Your One-Time Password (OTP)";
        }

        @Override
        public String buildContent(Map<String, String> vars) {
            return wrap(
                    "One-Time Password",
                    paragraph(
                            "Enter the code below to complete your login. " +
                                    "This code expires in <strong>" + safe(vars.get("expiry")) + " minutes</strong>."
                    ),
                    otpBlock(vars.get("otp")),
                    securityFooter(true)
            );
        }

        @Override
        public String buildUiMessage(NotificationEntity entity) {
            return "A one-time password (OTP) was generated for your login at " + timeOf(entity)
                    + ". Enter it on the login screen to continue. "
                    + "If you did not request this, ignore this notification and secure your account immediately.";
        }
    },

    PASSWORD {
        @Override
        public String getSubject() {
            return "Family Bank Recon Master - Your First Time Password";
        }

        @Override
        public String buildContent(Map<String, String> vars) {
            String email    = safe(vars.get("username"));
            String password = vars.get("password");
            String appLink  = vars.get("appLink");
            System.out.println("appLink = [" + vars.get("appLink") + "]");
            System.out.println("full link = [" + appLink + "]");
            String loginButton =
                    "<div style=\"margin:24px 0; text-align:center;\">" +
                            "<a href=\"" + appLink + "\" " +
                            "style=\"background-color:#2A5CAA;" +
                            "color:#FFFFFF;" +
                            "padding:12px 28px;" +
                            "text-decoration:none;" +
                            "border-radius:6px;" +
                            "font-size:14px;" +
                            "font-weight:600;" +
                            "display:inline-block;\">" +
                            "Login to Recon Master" +
                            "</a>" +
                            "</div>" +
                            "<div style=\"text-align:center; margin-top:8px; font-size:11px; color:#888888; word-break:break-all;\">" +
                            "Or open this link: " +
                            "<a href=\"" + appLink + "\" style=\"color:#2A5CAA;\">" + appLink + "</a>" +
                            "</div>";

            return wrap(
                    "Your Temporary Password",
                    paragraph(
                            "Hello <strong>" + email + "</strong>, your account has been created. " +
                                    "Use the password below to log in. You will be required to change it on first login."
                    ),
                    passwordBlock(password) + loginButton,
                    supportFooter(false)
            );
        }

        @Override
        public String buildUiMessage(NotificationEntity entity) {
            return "Your account was created and a temporary password was issued on " + timeOf(entity)
                    + ". Go to the login screen, sign in with the temporary password, "
                    + "and you will be prompted to set a permanent password before you can continue.";
        }
    },

    PASSWORD_RESET {
        @Override
        public String getSubject() {
            return "Family Bank Recon Master - Your Password Has Been Reset";
        }

        @Override
        public String buildContent(Map<String, String> vars) {

            return wrap(
                    "Your Password Has Been Reset",
                    paragraph(
                            "An administrator has reset your password. " +
                                    "Use the password below to log in. You will be required to set a new password immediately."
                    ),
                    passwordBlock(vars.get("password")),
                    securityFooter(false)
            );
        }

        @Override
        public String buildUiMessage(NotificationEntity entity) {
            return "An administrator reset your password on " + timeOf(entity)
                    + ". Go to the login screen and sign in with the new password sent to your email; "
                    + "you will be required to set a new password immediately. "
                    + "If you did not expect this, contact support right away.";
        }
    },

    PASSWORD_FORGOT_REQUEST {
        @Override
        public String getSubject() {
            return "Family Bank Recon Master - Password Reset Request";
        }

        @Override
        public String buildContent(Map<String, String> vars) {

            return wrap(
                    "Password Reset Request",
                    paragraph(
                            "We received a request to reset your password. " +
                                    "Use the OTP below to proceed. It expires in <strong>" +
                                    safe(vars.get("expiry")) + " minutes</strong>."
                    ),
                    otpBlock(vars.get("otp")),
                    securityFooter(true)
            );
        }

        @Override
        public String buildUiMessage(NotificationEntity entity) {
            return "A password reset was requested for your account on " + timeOf(entity)
                    + ". Check your email for the OTP and enter it on the password reset screen to continue. "
                    + "If you did not request this, contact support immediately.";
        }
    },

    SFTP_FAILURE {
        @Override
        public String getSubject() {
            return "Family Bank Recon Master - SFTP Pull Failure Alert";
        }

        @Override
        public String buildContent(Map<String, String> vars) {
            return wrap(
                    "SFTP Pull Failure Alert",
                    paragraph(
                            "An error occurred during the scheduled SFTP pull for the following resource:"
                    ),
                    failureBlock(vars),
                    securityFooter(false)
            );
        }

        @Override
        public String buildUiMessage(NotificationEntity entity) {
            return "The scheduled SFTP pull for \"" + nameOf(entity) + "\" failed on " + timeOf(entity)
                    + ". Go to the SFTP / Data Retrieval module, locate this resource, "
                    + "check the connection and file path settings, and trigger a manual retry.";
        }
    },
    CHECKER {
        @Override
        public String getSubject() {
            return "Family Bank Recon Master - Action Pending Your Approval";
        }

        @Override
        public String buildContent(Map<String, String> vars) {
            String appLink = vars.get("appLink");
            String actionButton =
                    "<div style=\"margin:24px 0; text-align:center;\">" +
                            "<a href=\"" + appLink + "\" " +
                            "style=\"background-color:#2A5CAA;" +
                            "color:#FFFFFF;" +
                            "padding:12px 28px;" +
                            "text-decoration:none;" +
                            "border-radius:6px;" +
                            "font-size:14px;" +
                            "font-weight:600;" +
                            "display:inline-block;\">" +
                            "Review &amp; Approve" +
                            "</a>" +
                            "</div>" +
                            "<div style=\"text-align:center; margin-top:8px; font-size:11px; color:#888888; word-break:break-all;\">" +
                            "Or open this link: " +
                            "<a href=\"" + appLink + "\" style=\"color:#2A5CAA;\">" + appLink + "</a>" +
                            "</div>";

            return wrap(
                    "Action Pending Your Approval",
                    paragraph(
                            "Hello <strong>" + "Checker" + "</strong>, " +
                                    "<strong>" + safe(vars.get("makerName")) + "</strong> has submitted an action that requires your approval."
                    ),
                    checkerActionBlock(vars) + actionButton,
                    supportFooter(false)
            );
        }

        @Override
        public String buildUiMessage(NotificationEntity entity) {
            return "A " + actionOf(entity) + " action on \"" + nameOf(entity)
                    + "\" was submitted by " + safe(entity.getInitiatedBy()) + " on " + timeOf(entity)
                    + " and is waiting for your review. "
                    + "Go to Approvals > Pending Approvals, open this request, "
                    + "and approve or reject it to complete the workflow.";
        }
    },

    MAKER {
        @Override
        public String getSubject() {
            return "Family Bank Recon Master - Your Submission Has Been Reviewed";
        }

        @Override
        public String buildContent(Map<String, String> vars) {
            String status = vars.get("status"); // "APPROVED" or "REJECTED"
            boolean approved = "APPROVED".equalsIgnoreCase(status);

            return wrap(
                    approved ? "Your Submission Was Approved" : "Your Submission Was Rejected",
                    paragraph(
                            "Hello <strong>" + safe(vars.get("makerName")) + "</strong>, " +
                                    "<strong>" + safe(vars.get("checkerName")) + "</strong> has " +
                                    (approved ? "approved" : "rejected") +
                                    " your recent submission."
                    ),
                    makerResultBlock(vars, approved),
                    supportFooter(false)
            );
        }

        @Override
        public String buildUiMessage(NotificationEntity entity) {
            String outcome = entity.getOutcome();
            boolean approved = "APPROVED".equalsIgnoreCase(outcome);
            String result = outcome != null ? outcome : "reviewed";
            return "Your " + actionOf(entity) + " submission on \"" + nameOf(entity)
                    + "\" was " + result.toLowerCase() + " on " + timeOf(entity) + "."
                    + (approved
                        ? " The changes have been applied successfully."
                        : " Please review any remarks and resubmit if needed.");
        }
    },

    RECONCILIATION {
        @Override
        public String getSubject() {
            return "Family Bank Recon Master - Reconciliation Result";
        }

        @Override
        public String buildContent(Map<String, String> vars) {
            return wrap(
                    "Reconciliation Result",
                    paragraph(
                            "The reconciliation job for <strong>" + safe(vars.get("resourceName")) + "</strong> " +
                                    "has completed. Below is the summary."
                    ),
                    reconciliationBlock(vars),
                    supportFooter(false)
            );
        }

        @Override
        public String buildUiMessage(NotificationEntity entity) {
            return "Reconciliation for \"" + nameOf(entity) + "\" completed on " + timeOf(entity)
                    + ". Go to Reconciliation > Results and open this run to review matched records, "
                    + "unmatched items, and exceptions. Unmatched items and exceptions may need manual resolution.";
        }
    },
    ROLLBACK {
        @Override
        public String getSubject() {
            return "Family Bank Recon Master - Reconciliation Result";
        }

        @Override
        public String buildContent(Map<String, String> vars) {
            return wrap(
                    "Reconciliation Result",
                    paragraph(
                            "The rollback  request for <strong>" + safe(vars.get("resourceName")) + "</strong> " +
                                    "has completed. Below is the summary."
                    ),
                    reconciliationBlock(vars),
                    supportFooter(false)
            );
        }

        @Override
        public String buildUiMessage(NotificationEntity entity) {
            return "The rollback request for \"" + nameOf(entity) + "\" completed on " + timeOf(entity)
                    + ". Go to Reconciliation > History and open this record to confirm the previous state "
                    + "was restored correctly before resuming any dependent processes.";
        }
    },
    REPORTS {
        @Override
        public String getSubject() {
            return "Family Bank Recon Master - Reconciliation Result";
        }

        @Override
        public String buildContent(Map<String, String> vars) {
            return wrap(
                    "Reconciliation Result",
                    paragraph(
                            "The "+safe(vars.get("reportName"))+ " report request for <strong>" + safe(vars.get("resourceName")) + "</strong> " +
                                    "has completed. Below is the summary."
                    ),
                    reconciliationBlock(vars),
                    supportFooter(false)
            );
        }

        @Override
        public String buildUiMessage(NotificationEntity entity) {
            return "Your report request for \"" + nameOf(entity) + "\" completed on " + timeOf(entity)
                    + ". Go to Reports > Generated Reports to view or download it.";
        }
    },

    DATARETRIEVAL {
        @Override
        public String getSubject() {
            return "Family Bank Recon Master - Data Retrieval Complete";
        }

        @Override
        public String buildContent(Map<String, String> vars) {
            return wrap(
                    "Data Retrieval Complete",
                    paragraph(
                            "The scheduled data retrieval for <strong>" + safe(vars.get("resourceName")) + "</strong> " +
                                    "has completed successfully."
                    ),
                    dataRetrievalBlock(vars),
                    supportFooter(false)
            );
        }

        @Override
        public String buildUiMessage(NotificationEntity entity) {
            return "Data retrieval for \"" + nameOf(entity) + "\" completed successfully on " + timeOf(entity)
                    + ". Go to Data Retrieval > History to view the retrieved records or download the file.";
        }
    },

    BRANCH_VARIANCE_ALERT {
        @Override
        public String getSubject() {
            return "Family Bank Recon Master - Outstanding Variance Alert";
        }

        @Override
        public String buildContent(Map<String, String> vars) {
            return wrap(
                    "Outstanding Variance Detected",
                    paragraph(
                            "An outstanding variance has been recorded for this branch during Cash Balances reconciliation. "
                                    + "Please review the details below and take the necessary action."
                    ),
                    branchVarianceBlock(vars),
                    supportFooter(false)
            );
        }

        @Override
        public String buildUiMessage(NotificationEntity entity) {
            return "An outstanding variance was detected for your branch on " + timeOf(entity)
                    + ". Please review the reconciliation results and resolve the variance.";
        }
    },;



    // =========================
    // STYLES
    // =========================

    private static final String FONT =
            "font-family:'Roboto',Arial,Helvetica,sans-serif;";

    private static final String LABEL =
            FONT +
                    "font-size:10px;" +
                    "font-weight:600;" +
                    "color:#9CA3AF;" +
                    "text-transform:uppercase;" +
                    "letter-spacing:1px;" +
                    "margin:0 0 10px 0;";

    private static final String HEAD =
            FONT +
                    "font-size:18px;" +
                    "font-weight:600;" +
                    "color:#111827;" +
                    "margin:0 0 16px 0;";

    private static final String BODY =
            FONT +
                    "font-size:13px;" +
                    "color:#4B5563;" +
                    "line-height:1.7;" +
                    "margin:0 0 20px 0;";

    private static final String FINE =
            FONT +
                    "font-size:12px;" +
                    "color:#9CA3AF;" +
                    "line-height:1.6;" +
                    "margin:0 0 8px 0;";

    private static final String LINK =
            "color:#2A5CAA;" +
                    "text-decoration:none;" +
                    "font-weight:500;";

    private static final DateTimeFormatter UI_TIME_FORMAT =
            DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm");

    // =========================
    // TEMPLATE HELPERS
    // =========================

    private static String wrap(
            String heading,
            String intro,
            String block,
            String footer
    ) {

        return
                "<h2 style=\"" + HEAD + "\">" + heading + "</h2>" +
                        intro +
                        block +
                        "<hr style=\"border:none;border-top:1px solid #F3F4F6;margin:20px 0;\">" +
                        footer;
    }

    private static String paragraph(String content) {
        return "<p style=\"" + BODY + "\">" + content + "</p>";
    }

    private static String otpBlock(String otp) {
        return codeBlock(otp, "OTP", true);
    }

    private static String passwordBlock(String password) {
        return codeBlock(password, "Temporary Password", false);
    }

    private static String failureBlock(Map<String, String> vars) {
        return
                "<div style=\"" +
                        "margin:0 0 20px 0;" +
                        "padding:15px;" +
                        "background-color:#FEF2F2;" +
                        "border-left:4px solid #EF4444;" +
                        "border-radius:4px;\">" +

                        "<p style=\"" + LABEL + "\">Resource Name</p>" +
                        "<p style=\"" + BODY + "margin-bottom:10px; font-weight:bold;\">" + safe(vars.get("resourceName")) + "</p>" +

                        "<p style=\"" + LABEL + "\">Failure Reason</p>" +
                        "<p style=\"" + BODY + "margin-bottom:10px; color:#B91C1C;\">" + safe(vars.get("reason")) + "</p>" +

                        "<p style=\"" + LABEL + "\">Time of Failure</p>" +
                        "<p style=\"" + BODY + "margin-bottom:0;\">" + safe(vars.get("time")) + "</p>" +

                        "</div>";
    }

    private static String codeBlock(
            String value,
            String label,
            boolean spaced
    ) {

        return
                "<div style=\"" +
                        "margin:0 0 20px 0;" +
                        "padding:10px 13px;" +
                        "background-color:#F9FAFB;" +
                        "border-left:1px solid #2A5CAA;" +
                        "border-radius:3px;\">" +

                        "<p style=\"" + LABEL + "\">" + label + "</p>" +

                        "<span style=\"" +
                        "font-family:monospace;" +
                        "font-size:20px;" +
                        "font-weight:700;" +
                        "color:#111827;" +
                        (spaced ? "letter-spacing:5px;" : "") +
                        "\">" +
                        safe(value) +
                        "</span>" +

                        "</div>";
    }

    private static String supportFooter(boolean otp) {
        String supportEmail = bankProperties.getSupportEmails().isEmpty()
                ? ""
                : bankProperties.getSupportEmails().get(0);

        String extensions =
                String.join(
                " or ",
                bankProperties.getListExtensions()
        );

        return
                "<p style=\"" + FINE + "\">" +
                        "If you did not expect this email, contact us immediately at " +
                        "<a href=\"mailto:" + safe(supportEmail) +
                        "\" style=\"" + LINK + "\">" +
                        safe(supportEmail) +
                        "</a>." +
                        "</p>" +

                        "<p style=\"" + FINE + "\">" +
                        "Contact EXT. " + safe(extensions) + "." +
                        "</p>" +

                        (otp
                                ? "<p style=\"" + FINE + "\">" +
                                "Never share this OTP with anyone, including Family Bank staff." +
                                "</p>"
                                : "");
    }

    private static String securityFooter(boolean otp) {
        String supportEmail =
                bankProperties.getSupportEmails().isEmpty()
                ? ""
                : bankProperties.getSupportEmails().get(0);

        String extensions =
                String.join(
                " or ",
                bankProperties.getListExtensions()
        );

        return
                "<p style=\"" + FINE + "\">" +
                        "If you did not initiate this request, contact us immediately at " +
                        "<a href=\"mailto:" + safe(supportEmail) +
                        "\" style=\"" + LINK + "\">" +
                        safe(supportEmail) +
                        "</a> " +
                        "or Contact EXT. " + safe(extensions) + "." +
                        "</p>" +

                        "<p style=\"" + FINE + "\">" +
                        (otp
                                ? "Never share this OTP with anyone, including Family Bank staff."
                                : "Never share your password with anyone, including Family Bank staff.") +
                        "</p>";
    }
    private static String checkerActionBlock(Map<String, String> vars) {
        return
                "<div style=\"" +
                        "margin:0 0 20px 0;" +
                        "padding:15px;" +
                        "background-color:#EFF6FF;" +
                        "border-left:4px solid #2A5CAA;" +
                        "border-radius:4px;\">" +

                        "<p style=\"" + LABEL + "\">Action Type</p>" +
                        "<p style=\"" + BODY + "margin-bottom:10px; font-weight:bold;\">" + safe(vars.get("actionType")) + "</p>" +

                        "<p style=\"" + LABEL + "\">Entity / Resource</p>" +
                        "<p style=\"" + BODY + "margin-bottom:10px;\">" + safe(vars.get("entityName")) + "</p>" +

                        "<p style=\"" + LABEL + "\">Description</p>" +
                        "<p style=\"" + BODY + "margin-bottom:10px;\">" + safe(vars.get("description")) + "</p>" +

                        "<p style=\"" + LABEL + "\">Submitted At</p>" +
                        "<p style=\"" + BODY + "margin-bottom:0;\">" + safe(vars.get("submittedAt")) + "</p>" +

                        "</div>";
    }

    private static String makerResultBlock(Map<String, String> vars, boolean approved) {
        String bgColor    = approved ? "#F0FDF4" : "#FEF2F2";
        String borderColor = approved ? "#22C55E" : "#EF4444";
        String statusColor = approved ? "#15803D" : "#B91C1C";

        return
                "<div style=\"" +
                        "margin:0 0 20px 0;" +
                        "padding:15px;" +
                        "background-color:" + bgColor + ";" +
                        "border-left:4px solid " + borderColor + ";" +
                        "border-radius:4px;\">" +

                        "<p style=\"" + LABEL + "\">Status</p>" +
                        "<p style=\"" + BODY + "margin-bottom:10px; font-weight:bold; color:" + statusColor + ";\">" +
                        safe(vars.get("status")) +
                        "</p>" +

                        "<p style=\"" + LABEL + "\">Action Type</p>" +
                        "<p style=\"" + BODY + "margin-bottom:10px;\">" + safe(vars.get("actionType")) + "</p>" +

                        "<p style=\"" + LABEL + "\">Entity / Resource</p>" +
                        "<p style=\"" + BODY + "margin-bottom:10px;\">" + safe(vars.get("entityName")) + "</p>" +

                        (vars.get("remarks") != null && !vars.get("remarks").isEmpty()
                                ?
                                "<p style=\"" + LABEL + "\">Checker Remarks</p>" +
                                        "<p style=\"" + BODY + "margin-bottom:10px;\">" + safe(vars.get("remarks")) + "</p>"
                                : "") +

                        "<p style=\"" + LABEL + "\">Reviewed At</p>" +
                        "<p style=\"" + BODY + "margin-bottom:0;\">" + safe(vars.get("reviewedAt")) + "</p>" +

                        "</div>";
    }

    private static String reconciliationBlock(Map<String, String> vars) {
        return
                "<div style=\"" +
                        "margin:0 0 20px 0;" +
                        "padding:15px;" +
                        "background-color:#F9FAFB;" +
                        "border-left:4px solid #2A5CAA;" +
                        "border-radius:4px;\">" +

                        "<p style=\"" + LABEL + "\">Resource</p>" +
                        "<p style=\"" + BODY + "margin-bottom:10px; font-weight:bold;\">" + safe(vars.get("resourceName")) + "</p>" +

                        "<p style=\"" + LABEL + "\">Total Records</p>" +
                        "<p style=\"" + BODY + "margin-bottom:10px;\">" + safe(vars.get("totalRecords")) + "</p>" +

                        "<p style=\"" + LABEL + "\">Matched</p>" +
                        "<p style=\"" + BODY + "margin-bottom:10px; color:#15803D; font-weight:bold;\">" + safe(vars.get("matched")) + "</p>" +

                        "<p style=\"" + LABEL + "\">Unmatched</p>" +
                        "<p style=\"" + BODY + "margin-bottom:10px; color:#B91C1C; font-weight:bold;\">" + safe(vars.get("unmatched")) + "</p>" +

                        "<p style=\"" + LABEL + "\">Exceptions</p>" +
                        "<p style=\"" + BODY + "margin-bottom:10px; color:#D97706; font-weight:bold;\">" + safe(vars.get("exceptions")) + "</p>" +

                        "<p style=\"" + LABEL + "\">Completed At</p>" +
                        "<p style=\"" + BODY + "margin-bottom:0;\">" + safe(vars.get("completedAt")) + "</p>" +

                        "</div>";
    }

    private static String dataRetrievalBlock(Map<String, String> vars) {
        return
                "<div style=\"" +
                        "margin:0 0 20px 0;" +
                        "padding:15px;" +
                        "background-color:#F9FAFB;" +
                        "border-left:4px solid #2A5CAA;" +
                        "border-radius:4px;\">" +

                        "<p style=\"" + LABEL + "\">Resource</p>" +
                        "<p style=\"" + BODY + "margin-bottom:10px; font-weight:bold;\">" + safe(vars.get("resourceName")) + "</p>" +

                        "<p style=\"" + LABEL + "\">Source</p>" +
                        "<p style=\"" + BODY + "margin-bottom:10px;\">" + safe(vars.get("source")) + "</p>" +

                        "<p style=\"" + LABEL + "\">Records Retrieved</p>" +
                        "<p style=\"" + BODY + "margin-bottom:10px; font-weight:bold;\">" + safe(vars.get("recordsRetrieved")) + "</p>" +

                        "<p style=\"" + LABEL + "\">File / Reference</p>" +
                        "<p style=\"" + BODY + "margin-bottom:10px;\">" + safe(vars.get("fileReference")) + "</p>" +

                        "<p style=\"" + LABEL + "\">Retrieved At</p>" +
                        "<p style=\"" + BODY + "margin-bottom:0;\">" + safe(vars.get("retrievedAt")) + "</p>" +

                        "</div>";
    }
    private static String branchVarianceBlock(Map<String, String> vars) {
        return
                "<div style=\"" +
                        "margin:0 0 20px 0;" +
                        "padding:15px;" +
                        "background-color:#FEF2F2;" +
                        "border-left:4px solid #EF4444;" +
                        "border-radius:4px;\">" +

                        "<p style=\"" + LABEL + "\">Branch</p>" +
                        "<p style=\"" + BODY + "margin-bottom:10px; font-weight:bold;\">" + safe(vars.get("branch")) + "</p>" +

                        "<p style=\"" + LABEL + "\">Currency</p>" +
                        "<p style=\"" + BODY + "margin-bottom:10px;\">" + safe(vars.get("currency")) + "</p>" +

                        "<p style=\"" + LABEL + "\">GL Number</p>" +
                        "<p style=\"" + BODY + "margin-bottom:10px;\">" + safe(vars.get("glNumber")) + "</p>" +

                        "<p style=\"" + LABEL + "\">Core Closing Balance</p>" +
                        "<p style=\"" + BODY + "margin-bottom:10px;\">" + safe(vars.get("sourceClosing")) + "</p>" +

                        "<p style=\"" + LABEL + "\">Vault Closing Balance</p>" +
                        "<p style=\"" + BODY + "margin-bottom:10px;\">" + safe(vars.get("destinationClosing")) + "</p>" +

                        "<p style=\"" + LABEL + "\">Net Variance</p>" +
                        "<p style=\"" + BODY + "margin-bottom:10px; color:#B91C1C; font-weight:bold;\">" + safe(vars.get("netVariance")) + "</p>" +

                        "<p style=\"" + LABEL + "\">Recon Date</p>" +
                        "<p style=\"" + BODY + "margin-bottom:0;\">" + safe(vars.get("reconDate")) + "</p>" +

                        "</div>";
    }

    private static String safe(String value) {
        return value == null ? "" : value
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;");
    }

    // =========================
    // UI MESSAGE HELPERS
    // =========================

    private static String timeOf(NotificationEntity entity) {
        return entity.getNotificationTime() == null
                ? "an unknown time"
                : entity.getNotificationTime().format(UI_TIME_FORMAT);
    }


    private static String actionOf(NotificationEntity entity) {
        return entity.getActionType() == null
                ? "an"
                : entity.getActionType();
    }


    private static String nameOf(NotificationEntity entity) {
        if (entity.getEntityName() != null && !entity.getEntityName().isBlank()) {
            return safe(entity.getEntityName());
        }
        return entity.getEntityId() != null ? safe(entity.getEntityId()) : "this item";
    }

    public abstract String getSubject();

    public abstract String buildContent(Map<String, String> vars);


    public abstract String buildUiMessage(NotificationEntity entity);

    private static BankProperties bankProperties;

    public static void setBankProperties(BankProperties properties) {
        NotificationType.bankProperties = properties;
    }
}