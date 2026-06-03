package co.ke.emtechhousee.emtr.notificationengine.enums;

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
    },
    CHECKER {
        @Override
        public String getSubject() {
            return "";
        }

        @Override
        public String buildContent(Map<String, String> vars) {
            return "";
        }
    },
    MAKER {
        @Override
        public String getSubject() {
            return "";
        }

        @Override
        public String buildContent(Map<String, String> vars) {
            return "";
        }
    },
    RECONCILIATION {
        @Override
        public String getSubject() {
            return "";
        }

        @Override
        public String buildContent(Map<String, String> vars) {
            return "";
        }
    },
    DATARETRIEVAL {
        @Override
        public String getSubject() {
            return "";
        }

        @Override
        public String buildContent(Map<String, String> vars) {
            return "";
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

        return
                "<p style=\"" + FINE + "\">" +
                        "If you did not expect this email, contact us immediately at " +
                        "<a href=\"mailto:servicedesk@familybank.com\" style=\"" + LINK + "\">" +
                        "servicedesk@familybank.com</a>." +
                        "</p>" +

                        (otp
                                ? "<p style=\"" + FINE + "\">" +
                                  "Never share this OTP with anyone, including Family Bank staff." +
                                  "</p>"
                                : "");
    }

    private static String securityFooter(boolean otp) {

        return
                "<p style=\"" + FINE + "\">" +
                        "If you did not initiate this request, contact us immediately at " +
                        "<a href=\"mailto:servicedesk@familybank.com\" style=\"" + LINK + "\">" +
                        "servicedesk@familybank.com</a> " +
                        "or call +254 709 876 000." +
                        "</p>" +

                        "<p style=\"" + FINE + "\">" +
                        (otp
                                ? "Never share this OTP with anyone, including Family Bank staff."
                                : "Never share your password with anyone, including Family Bank staff.") +
                        "</p>";
    }

    private static String safe(String value) {
        return value == null ? "" : value
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;");
    }

    public abstract String getSubject();

    public abstract String buildContent(Map<String, String> vars);
}