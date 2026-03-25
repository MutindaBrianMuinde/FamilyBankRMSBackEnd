package co.ke.emtechhousee.emtr.MailComponent.enums;

public enum NotificationType {

    LOGIN_OTP{
       @Override
        public String getSubject() {
            return "Family Bank Recon Master - Your One-Time Password (OTP) ";
        }

    },
    PASSWORD{
        @Override
                public String getSubject(){
            return "Family Bank Recon Master - Your First Time Password  ";

        }
    },
    PASSWORD_RESET{
        @Override
            public String getSubject(){
            return "Family Bank Recon Master - Your Password Reset ";
        }
    },
PASSWORD_FORGOT_REQUEST{
        @Override
            public String getSubject(){
            return "Family Bank Recon Master - Your Forgot Password Request OTP  ";
        }
};
    public abstract String getSubject();

}
