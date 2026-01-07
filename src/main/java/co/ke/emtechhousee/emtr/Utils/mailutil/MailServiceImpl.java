package co.ke.emtechhousee.emtr.Utils.mailutil;

import co.ke.emtechhousee.emtr.Utils.mailutil.config.MailConfig;
import co.ke.emtechhousee.emtr.Utils.mailutil.records.MailConfigRequestDTO;
import co.ke.emtechhousee.emtr.exceptions.custom.ResourceNotFoundException;
import com.google.api.client.auth.oauth2.Credential;
import com.google.api.client.googleapis.auth.oauth2.GoogleAuthorizationCodeFlow;
import com.google.api.client.googleapis.auth.oauth2.GoogleClientSecrets;
import com.google.api.client.googleapis.auth.oauth2.GoogleTokenResponse;
import com.google.api.client.googleapis.javanet.GoogleNetHttpTransport;
import com.google.api.client.json.jackson2.JacksonFactory;
import com.google.api.services.gmail.Gmail;
import com.google.api.services.gmail.model.ListMessagesResponse;
import com.google.api.services.gmail.model.Message;
import com.google.api.services.gmail.model.MessagePart;
import com.google.api.services.gmail.model.MessagePartBody;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.util.*;

@Service
public class MailServiceImpl implements MailService {

    private final GoogleAuthorizationCodeFlow flow;
    private final GoogleClientSecrets clientSecrets;
    private final MailConfig mailConfig;
    private final MailConfigRepository mailConfigRepository;

    @Value("${mail.download-directory}")
    private String downloadDir;

    private Credential credential;


    public MailServiceImpl(GoogleAuthorizationCodeFlow flow, GoogleClientSecrets clientSecrets, MailConfig mailConfig, MailConfigRepository mailConfigRepository) {
        this.flow = flow;
        this.clientSecrets = clientSecrets;
        this.mailConfig = mailConfig;
        this.mailConfigRepository = mailConfigRepository;
    }

    @Override
    public void createConfiguration(MailConfigRequestDTO mailConfigRequestDTO) {
        mailConfigRepository.save(MailConfigRequestDTO.fromResponseDtoToEntity(mailConfigRequestDTO));
    }

    @Override
    public void updateConfiguration(MailConfigRequestDTO mailConfigRequestDTO) {
       var mail= mailConfigRepository.findById(mailConfigRequestDTO.id()).orElseThrow(()->new ResourceNotFoundException("Mail config not found"));
       mail.setEmail(mailConfigRequestDTO.email());
       mail.setFileNames(mailConfigRequestDTO.fileNames());
       mail.setDownloadDir(mailConfigRequestDTO.downloadDir());
       mail.setDownloadInterval(mailConfigRequestDTO.downloadInterval());
       mail.setUpdatedAt(LocalDateTime.now());
       mailConfigRepository.save(mail);


    }

    @Override
    public MailConfigRequestDTO getConfigurationById(Long id) {
        return MailConfigRequestDTO.fromEntityToResponseDto(mailConfigRepository.findById(id)
                .orElseThrow(()->new ResourceNotFoundException("Mail config not found")));
    }

    @Override
    public Page<MailConfigRequestDTO> getConfigurations(Pageable pageable) {
      return   mailConfigRepository
              .findAll(pageable).map(MailConfigRequestDTO::fromEntityToResponseDto);
    }

    @Override
    public MailConfigRequestDTO getConfigurationsSet() {
        return MailConfigRequestDTO.fromEntityToResponseDto(mailConfigRepository.findAll().getFirst());
    }


    @Override
    public void resetCredential() {
        this.credential = null;
    }

    // Generate login URL
    @Override
    public String getAuthorizationUrl() {
        String url= flow.newAuthorizationUrl()
                .setRedirectUri(clientSecrets.getWeb().getRedirectUris().get(0)) // ✅ Use clientSecrets here
                .build();
//        handleAuthorizationCode(url.code());
        return url;
    }

    // Handle redirect code
    @Override
    public void handleAuthorizationCode(String code) throws Exception {
        GoogleTokenResponse tokenResponse = flow.newTokenRequest(code)
                .setRedirectUri(clientSecrets.getWeb().getRedirectUris().get(0))
                .execute();

        credential = flow.createAndStoreCredential(tokenResponse, "user");
    }

    @Override
    @Scheduled(cron = "${mail.download-intervals}")
    public void readInboxAndDownloadAttachments() throws Exception {
        Boolean configurable=mailConfig.getConfigurable();
        if (credential == null) throw new RuntimeException("Not authorized yet");

        Gmail service = new Gmail.Builder(
                GoogleNetHttpTransport.newTrustedTransport(),
                JacksonFactory.getDefaultInstance(),
                credential
        ).setApplicationName("EMTR Gmail Service").build();

        long time =configurable?getConfigurationsSet().downloadInterval(): System.currentTimeMillis() / 1000 - mailConfig.getIntervals();
//        String query = "after:" + time + " has:attachment";
        String query = "has:attachment (in:inbox OR in:spam) after:" + time;

        ListMessagesResponse messagesResponse = service.users().messages().list("me")
                .setQ(query)
                .execute();

        if (messagesResponse.getMessages() == null) return;

        // Define which filenames to download (add your patterns here)
        List<String> allowedFilenames = configurable?getConfigurationsSet().fileNames():mailConfig.getFileNames();

        // Track downloaded files to handle duplicates
        Map<String, Integer> filenameCounter = new HashMap<>();

        for (Message messageSummary : messagesResponse.getMessages()) {
            Message message = service.users().messages().get("me", messageSummary.getId()).execute();

            if (message.getPayload().getParts() != null) {
                for (MessagePart part : message.getPayload().getParts()) {
                    String filename = part.getFilename();

                    if (filename != null && !filename.isEmpty()) {
                        // Check if filename matches allowed list
                        if (allowedFilenames.contains(filename)) {
                            String attachId = part.getBody().getAttachmentId();
                            MessagePartBody attachPart = service.users().messages()
                                    .attachments()
                                    .get("me", message.getId(), attachId)
                                    .execute();

                            byte[] fileBytes = Base64.getUrlDecoder().decode(attachPart.getData());

                            // Generate unique filename with counter
                            String uniqueFilename = generateUniqueFilename(filename, filenameCounter);
                            Path path = Paths.get(downloadDir, uniqueFilename);

                            // Sanitize path to prevent directory traversal
                            if (!path.normalize().startsWith(Paths.get(downloadDir).normalize())) {
                                System.err.println("Security: Rejected unsafe path for " + filename);
                                continue;
                            }

                            Files.write(path, fileBytes);
                            System.out.println("Downloaded: " + uniqueFilename);
                        }
                    }
                }
            }
        }
    }

    @Override
    public void uploadSecretFile(MultipartFile file) throws IOException {
        if (file == null||file.isEmpty()) throw new IllegalArgumentException("Secret client file is required");
        Path dirPath = Paths.get(mailConfig.getSecretFileLocation());
        Files.createDirectories(dirPath);
        Path targetFile = dirPath.resolve("secret-client.json");

        Files.copy(file.getInputStream(),targetFile, StandardCopyOption.REPLACE_EXISTING);
    }

    private String generateUniqueFilename(String originalFilename, Map<String, Integer> counter) {
        // Get or initialize counter for this filename
        int count = counter.getOrDefault(originalFilename, 0) + 1;
        counter.put(originalFilename, count);

        // Split filename and extension
        int dotIndex = originalFilename.lastIndexOf('.');
        String nameWithoutExt = dotIndex > 0 ? originalFilename.substring(0, dotIndex) : originalFilename;
        String extension = dotIndex > 0 ? originalFilename.substring(dotIndex) : "";

        // Append counter: "report.pdf" becomes "report_1.pdf", "report_2.pdf", etc.
        return nameWithoutExt + "_" + count + extension;
    }
}

