package co.ke.emtechhousee.emtr.Utils.mailutil;

import co.ke.emtechhousee.emtr.StandardConfigs.ColumnConfigs.DTOs.ApiResponse;
import co.ke.emtechhousee.emtr.Utils.mailutil.records.MailConfigRequestDTO;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

@RestController
@RequestMapping("/api/v1/mail")
@RequiredArgsConstructor
public class MailControllerService {

    private final MailService mailService;

    @PostMapping("/upload-secret-file")
    public ResponseEntity<ApiResponse<String>> uploadSecretFile(@ModelAttribute("file") MultipartFile file) throws IOException {
        mailService.uploadSecretFile(file);
        return ResponseEntity.status(HttpStatus.CREATED).body(new ApiResponse<String>("Success",HttpStatus.CREATED.value(),null));
    }

//    @PostMapping("/create-email-configurations")
//    public ResponseEntity<ApiResponse> createEmailConfiguration(@RequestBody MailConfigRequestDTO mailConfigRequestDTO) {
//        mailService.createConfiguration(mailConfigRequestDTO);
//        return ResponseEntity.status(HttpStatus.CREATED).body(new ApiResponse<>("Success", HttpStatus.CREATED.value(), null));
//    }
//
//    @PutMapping("/update-configurations")
//    public ResponseEntity<ApiResponse> updateEmailConfiguration(@RequestBody MailConfigRequestDTO mailConfigRequestDTO) {
//        mailService.updateConfiguration(mailConfigRequestDTO);
//        return ResponseEntity.status(HttpStatus.OK).body(new ApiResponse<>("Success", HttpStatus.CREATED.value(), null));
//    }
//
//    @GetMapping("/get-all-configuraions")
//    public ResponseEntity<ApiResponse> getAllConfigurations(@RequestParam(defaultValue = "0") int pageNumber,
//                                                            @RequestParam(defaultValue = "50") int pageSize) {
//        return ResponseEntity.status(HttpStatus.OK).body(new ApiResponse<>("Success", HttpStatus.CREATED.value(),
//                mailService.getConfigurations(PageRequest.of(pageNumber, pageSize))));
//    }
//
//    @GetMapping("get-configurations-by-id")
//    public ResponseEntity<ApiResponse> getConfigurationById(@RequestParam Long id) {
//        return ResponseEntity.status(HttpStatus.OK).body(new ApiResponse<>("Success", HttpStatus.CREATED.value(),
//                mailService.getConfigurationById(id)));
//    }

    @PostMapping("/clear-credentials")
    public void clearCredentials() {
        mailService.resetCredential();
    }

    @GetMapping("/login")
    public ResponseEntity<Void> login() {
        String authUrl = mailService.getAuthorizationUrl();

        return ResponseEntity
                .status(HttpStatus.FOUND) // 302
                .header(HttpHeaders.LOCATION, authUrl)
                .build();
    }


    // Step 2: Google redirects here with code
    @GetMapping("/callback/google")
    public String callback(@RequestParam("code") String code) throws Exception {
        mailService.handleAuthorizationCode(code);
        return "Authorization successful! You can now download attachments.";
    }

    // Step 3: Download attachments
    @PostMapping("/download")
    public String downloadAttachments(@RequestBody int scheduledTimeInterval) throws Exception {
        mailService.readInboxAndDownloadAttachments(scheduledTimeInterval);
        return "Attachments downloaded to local folder!";
    }
}

