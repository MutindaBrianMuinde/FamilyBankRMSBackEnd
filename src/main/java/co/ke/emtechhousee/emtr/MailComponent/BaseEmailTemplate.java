package co.ke.emtechhousee.emtr.MailComponent;

public abstract class BaseEmailTemplate {


    protected static final String BASE_TEMPLATE = """
            <!DOCTYPE html>
            <html lang="en">
            <head>
                <meta charset="UTF-8">
                <meta name="viewport" content="width=device-width, initial-scale=1.0">
                <title>%s</title>
                <style>
                    body { font-family: 'Roboto', Arial, sans-serif; margin: 0; padding: 0; background-color: #F5F6F5; }
                    .container { max-width: 600px; margin: 0 auto; background-color: #FFFFFF; border-radius: 8px; overflow: hidden; }
                    .header { background-color: #2A5CAA; color: #FFFFFF; text-align: center; padding: 20px; }
                    .header img { max-width: 150px; }
                    .content { padding: 30px; color: #FFFFFF; }
                    .content h1 { font-size: 24px; color: #2A5CAA; }
                    .content p { font-size: 16px; line-height: 1.5; }
                    .details { background-color: #FFFFFF; padding: 20px; border-radius: 8px; margin: 20px 0; }
                    .details p { margin: 10px 0; font-size: 14px; }
                    .cta { text-align: center; margin: 20px 0; }
                    .cta a { display: inline-block; padding: 12px 24px; background-color: #D4A017; color: #FFFFFF; text-decoration: none; border-radius: 5px; font-weight: bold; }
                    .footer { background-color: #2A5CAA; color: #FFFFFF; text-align: center; padding: 20px; font-size: 12px; font-weight: 600; }
                    .footer a { color: #00A5E4; text-decoration: underline; }
                    @media only screen and (max-width: 600px) {
                        .container { width: 100%%; }
                        .content { padding: 20px; }
                        .header img { max-width: 120px; }
                    }
                </style>
            </head>
            <body>
                <div class="container">
                    <div class="header">
                        <img src="%s" alt="Family Bank Logo">
                        <h2>Family Bank</h2>
                    </div>
                    <div class="content">
                        %s
                    </div>
                    <div class="footer">
                        <p>Support: <a href="mailto:servicedesk@familybank.com">servicedesk@vicbank.com</a> | Phone: +254 709 876 000</p>
                        <p><a href="https://www.familybank.co.ke/terms">Terms of Use</a> | <a href="https://www.familybank.co.ke/privacy">Privacy Policy</a></p>
                        <p>Family Bank, Tatu City, Nairobi</p>
                        <p>Follow us: <a href="https://www.linkedin.com/company/family-bank">LinkedIn</a></p>

                    </div>
                </div>
            </body>
            </html>
            """;

//    public abstract String build(NotificationEvent event, String logoUrl);
}