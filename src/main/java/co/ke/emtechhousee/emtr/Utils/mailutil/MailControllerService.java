package co.ke.emtechhousee.emtr.Utils.mailutil;

import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;

@RestController
@RequestMapping("/api/v1/mail")
@RequiredArgsConstructor
public class MailControllerService {

    private final MailService mailService;

   @PostMapping("/clear-credentials")
   public void clearCredentials() {
       mailService.resetCredential();
   }


    // Step 1: Redirect user to Google login
    @GetMapping("/login")
    public String login(HttpServletResponse response) throws IOException {
        response.sendRedirect(mailService.getAuthorizationUrl());
        return "success";
    }

    // Step 2: Google redirects here with code
    @GetMapping("/callback/google")
    public String callback(@RequestParam("code") String code) throws Exception {
        mailService.handleAuthorizationCode(code);
        return "Authorization successful! You can now download attachments.";
    }

    // Step 3: Download attachments
    @PostMapping("/download")
    public String downloadAttachments() throws Exception {
        mailService.readInboxAndDownloadAttachments();
        return "Attachments downloaded to local folder!";
    }
}

