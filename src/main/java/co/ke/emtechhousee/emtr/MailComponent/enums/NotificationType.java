package co.ke.emtechhousee.emtr.MailComponent.enums;

public enum NotificationType {

    LOGIN_OTP{
       @Override
        public String getSubject() {
            return "Family Bank Recon Master - Your One-Time Password (OTP) ";
        }
    };
    public abstract String getSubject();
//    public String buildEmailContent(NotificationEvent event, EmailTemplateBuilder templateBuilder, String logoUrl) {
//        return templateBuilder.buildEmailContent(this, event, logoUrl);
//    }
}
