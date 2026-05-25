package co.ke.emtechhousee.emtr.MailComponent.enums;

public enum NotificationType {

    LOGIN_OTP {
        @Override
        public String getSubject() {
            return "Family Bank Recon Master - Your One-Time Password (OTP)";
        }

        @Override
        public String buildContent(java.util.Map<String, String> vars) {
            return """
                     <p style="font-size:13px; color:#6B7280; margin:0 0 24px 0; text-transform:uppercase; letter-spacing:1px; font-weight:600;">
                                    Login Verification
                                </p>
                    <h2 style="color:#2A5CAA; margin-top:0;">Your One-Time Password</h2>
                    <p style="font-size:15px; color:#444;">
                        Use the code below to complete your verification.
                        It expires in <strong> %s minutes</strong>.
                    </p>
                    <div style="margin:24px 0; padding:16px 40px; background-color:#F0F4FF;
                                text-align:center;">
                        <span style="font-size:36px; font-weight:700; letter-spacing:12px; color:#2A5CAA;">
                            %s
                        </span>
                    </div>
                    <p style="font-size:13px; color:#888; margin-top:24px;">
                        If you did not request this code, ignore this email or contact us at
                        <a href="mailto:servicedesk@familybank.com" style="color:#2A5CAA;">
                            servicedesk@familybank.com
                        </a>.
                    </p>
                    <p style="font-size:13px; color:#888;">
                        Do not share this code with anyone, including Family Bank staff.
                    </p>
                    """.formatted(vars.get("expiry"), vars.get("otp"));
        }
    },

    PASSWORD {
        @Override
        public String getSubject() {
            return "Family Bank Recon Master - Your First Time Password";
        }

        @Override
        public String buildContent(java.util.Map<String, String> vars) {
            return """
                        <p style="font-size:13px; color:#6B7280; margin:0 0 24px 0; text-transform:uppercase; letter-spacing:1px; font-weight:600;">
                                    First Time Verification
                                </p>
                    <h2 style="color:#2A5CAA; margin-top:0;">Welcome to Family Bank Recon Master</h2>
                    <p style="font-size:15px; color:#444;">
                        Hello <strong>%s</strong>, your account has been created.
                        Use the temporary password below to log in.
                    </p>
                    <div style="margin:24px 0; padding:16px 40px; background-color:#F0F4FF;
                             text-align:center;">
                        <span style="font-size:24px; font-weight:700; letter-spacing:6px; color:#2A5CAA;">
                            %s
                        </span>
                    </div>
                    
                    
                                    <div style="text-align:center; margin:30px 0;">
                                        <a href="%s"
                                           style="background-color:#2A5CAA;
                                                  color:#FFFFFF;
                                                  padding:14px 28px;
                                                  text-decoration:none;
                                                  border-radius:6px;
                                                  font-size:15px;
                                                  font-weight:600;
                                                  display:inline-block;">
                                            Login to Recon Master
                                        </a>
                                    </div>
                    
                                    <p style="font-size:13px; color:#666;">
                                        Or copy and paste this link into your browser:
                                    </p>
                    
                                    <p style="font-size:13px; word-break:break-all;">
                                        <a href="%s" style="color:#2A5CAA;">
                                            %s
                                        </a>
                                    </p>
                    <p style="font-size:13px; color:#888; margin-top:24px;">
                        You will be prompted to change this password on first login.
                        If you did not expect this email, contact us immediately at
                        <a href="mailto:servicedesk@familybank.com" style="color:#2A5CAA;">
                            servicedesk@familybank.com
                        </a>.
                    </p>
                    """  .formatted(
                    vars.get("username"),
                    vars.get("password"),
                    vars.get("appLink"),
                    vars.get("appLink"),
                    vars.get("appLink")




            );
        }
    },

    PASSWORD_RESET {
        @Override
        public String getSubject() {
            return "Family Bank Recon Master - Your Password Reset";
        }

        @Override
        public String buildContent(java.util.Map<String, String> vars) {
            return """
                        <p style="font-size:13px; color:#6B7280; margin:0 0 24px 0; text-transform:uppercase; letter-spacing:1px; font-weight:600;">
                                        Password Reset Verification
                                    </p>
                    <h2 style="color:#2A5CAA; margin-top:0;">Your One-Time Password</h2>
                    <p style="font-size:15px; color:#444;">
                    Your Password has been reset by ADMIN.
                        Use the password below to reset  your login.
                    </p>
                    <div style="margin:24px 0; padding:16px 40px; background-color:#F0F4FF;
                                text-align:center;">
                        <span style="font-size:36px; font-weight:700; letter-spacing:12px; color:#2A5CAA;">
                            %s
                        </span>
                    </div>
                    <p style="font-size:13px; color:#888; margin-top:24px;">
                        If you did not attempt to log in, contact us immediately at
                        <a href="mailto:servicedesk@familybank.com" style="color:#2A5CAA;">
                            servicedesk@familybank.com
                        </a>.
                    </p>
                    <p style="font-size:13px; color:#888;">
                        Do not share this code with anyone, including Family Bank staff.
                    </p>
                    """.formatted(vars.get("password"));
        }
    },

    PASSWORD_FORGOT_REQUEST {
        @Override
        public String getSubject() {
            return "Family Bank Recon Master - Your Forgot Password Request OTP";
        }

        @Override
        public String buildContent(java.util.Map<String, String> vars) {
            return """
                        <p style="font-size:13px; color:#6B7280; margin:0 0 24px 0; text-transform:uppercase; letter-spacing:1px; font-weight:600;">
                                    Forgot Password Verification
                                </p>
                    <h2 style="color:#2A5CAA; margin-top:0;">Forgot Password Request</h2>
                    <p style="font-size:15px; color:#444;">
                        We received a request to reset your password.
                        Use the OTP below to proceed. It expires in <strong>10 minutes</strong>.
                    </p>
                    <div style="margin:24px 0; padding:16px 40px; background-color:#F0F4FF;
                     text-align:center;">
                        <span style="font-size:36px; font-weight:700; letter-spacing:12px; color:#2A5CAA;">
                            %s
                        </span>
                    </div>
                    <p style="font-size:13px; color:#888; margin-top:24px;">
                        If you did not request this, ignore this email or contact us at
                        <a href="mailto:servicedesk@familybank.com" style="color:#2A5CAA;">
                            servicedesk@familybank.com
                        </a>.
                    </p>
                    <p style="font-size:13px; color:#888;">
                        Do not share this OTP with anyone, including Family Bank staff.
                    </p>
                    """.formatted(vars.get("otp"));
        }
    };

    public abstract String getSubject();

    public abstract String buildContent(java.util.Map<String, String> vars);
}