package co.ke.emtechhousee.emtr.Utils.mailutil;

import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Service.SourceLocationService;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.enums.SourceType;
import co.ke.emtechhousee.emtr.Utils.mailutil.config.MailConfig;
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
import jakarta.mail.*;
import jakarta.mail.search.ComparisonTerm;
import jakarta.mail.search.ReceivedDateTerm;
import jakarta.mail.search.SearchTerm;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@Service
@Slf4j
public class MailServiceImpl implements MailService {

    private final GoogleAuthorizationCodeFlow flow;
    private final GoogleClientSecrets clientSecrets;
    private final MailConfig mailConfig;
    private SourceLocationService sourceLocationService;

    @Value("${mail.download-directory}")
    private String downloadDir;

    private Credential credential;
    private Session session;
    private Store store;



    public MailServiceImpl(GoogleAuthorizationCodeFlow flow, GoogleClientSecrets clientSecrets, SourceLocationService sourceLocationService, MailConfigRepository mailConfigRepository,MailConfig mailConfig) {
        this.flow = flow;
        this.clientSecrets = clientSecrets;
        this.mailConfig = mailConfig;
        this.sourceLocationService = sourceLocationService;
    }

    /**
     * Initialize IMAP connection
     */
    public void initializeConnection() throws Exception {
        Boolean configurable = mailConfig.getConfigurable();
        var sourceConfigs=sourceLocationService.getSourceLocationBySourceType(SourceType.EMAIL);

        Properties props = new Properties();
        props.put("mail.store.protocol", "imaps");
        props.put("mail.imaps.host", configurable ?
                sourceConfigs.get(0).getHostname() :
                mailConfig.getImapHost());
        props.put("mail.imaps.port", configurable ?
                sourceConfigs.getFirst().getPort() :
                mailConfig.getImapPort());
        props.put("mail.imaps.ssl.enable", "true");
        props.put("mail.imaps.ssl.trust", "*");
        props.put("mail.imaps.timeout", "10000");
        props.put("mail.imaps.connectiontimeout", "10000");

        session = Session.getInstance(props);
        store = session.getStore("imaps");

        String username = configurable ?
                sourceConfigs.getFirst().getUsername() :
                mailConfig.getImapUsername();
        String password = configurable ?
                sourceConfigs.getFirst().getPassword():
                mailConfig.getImapPassword();

        store.connect(username, password);
    }

    /**
     * Check if connection is established
     */
    public boolean isConnected() {
        return store != null && store.isConnected();
    }

    /**
     * Close IMAP connection
     */
    public void closeConnection() {
        try {
            if (store != null && store.isConnected()) {
                store.close();
            }
        } catch (MessagingException e) {
            System.err.println("Error closing IMAP connection: " + e.getMessage());
        }
    }
//    @Override
//    public void createConfiguration(MailConfigRequestDTO mailConfigRequestDTO) {
//        mailConfigRepository.save(MailConfigRequestDTO.fromResponseDtoToEntity(mailConfigRequestDTO));
//    }
//
//    @Override
//    public void updateConfiguration(MailConfigRequestDTO mailConfigRequestDTO) {
//       var mail= mailConfigRepository.findById(mailConfigRequestDTO.id()).orElseThrow(()->new ResourceNotFoundException("Mail config not found"));
//       mail.setEmail(mailConfigRequestDTO.email());
//       mail.setFileNames(mailConfigRequestDTO.fileNames());
//       mail.setDownloadDir(mailConfigRequestDTO.downloadDir());
//       mail.setDownloadInterval(mailConfigRequestDTO.downloadInterval());
//       mail.setUpdatedAt(LocalDateTime.now());
//       mailConfigRepository.save(mail);
//
//
//    }

//    @Override
//    public MailConfigRequestDTO getConfigurationById(Long id) {
//        return MailConfigRequestDTO.fromEntityToResponseDto(mailConfigRepository.findById(id)
//                .orElseThrow(()->new ResourceNotFoundException("Mail config not found")));
//    }
//
//    @Override
//    public Page<MailConfigRequestDTO> getConfigurations(Pageable pageable) {
//      return   mailConfigRepository
//              .findAll(pageable).map(MailConfigRequestDTO::fromEntityToResponseDto);
//    }
//
//    @Override
//    public MailConfigRequestDTO getConfigurationsSet() {
//        return MailConfigRequestDTO.fromEntityToResponseDto(mailConfigRepository.findAll().getFirst());
//    }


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

//    @Scheduled(cron = "${mail.download-intervals}")
    @Override
    public void readInboxAndDownloadAttachmentsGmail(int sheduledTimeInterval) throws Exception {
        var sourceConfigs=sourceLocationService.getSourceLocationBySourceType(SourceType.EMAIL);

        Boolean configurable=mailConfig.getConfigurable();
        if (credential == null) throw new RuntimeException("Not authorized yet");

        Gmail service = new Gmail.Builder(
                GoogleNetHttpTransport.newTrustedTransport(),
                JacksonFactory.getDefaultInstance(),
                credential
        ).setApplicationName("EMTR Gmail Service").build();

        long time = configurable?System.currentTimeMillis() / 1000 -sheduledTimeInterval: System.currentTimeMillis() / 1000 - mailConfig.getIntervals();
//        String query = "after:" + time + " has:attachment";
        String query = "has:attachment (in:inbox OR in:spam) after:" + time;

        ListMessagesResponse messagesResponse = service.users().messages().list("me")
                .setQ(query)
                .execute();

        if (messagesResponse.getMessages() == null) return;

        // Define which filenames to download (add your patterns here)
        List<String> allowedFilenames = configurable?sourceConfigs.getFirst().getFileNames():mailConfig.getFileNames();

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
                            Path path = Paths.get(configurable?sourceConfigs.getFirst().getLocalPath():downloadDir, uniqueFilename);

                            // Sanitize path to prevent directory traversal
                            if (!path.normalize().startsWith(Paths.get(configurable?sourceConfigs.getFirst().getLocalPath():downloadDir).normalize())) {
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


    // Add a Set to track processed message IDs (class-level field)
    private final Set<String> processedMessageIds = ConcurrentHashMap.newKeySet();

//    @Scheduled(cron = "${mail.download-intervals}")
    public void readInboxAndDownloadAttachments(int scheduledTimeInterval ) throws Exception {
        var sourceConfigs=sourceLocationService.getSourceLocationBySourceType(SourceType.EMAIL);

        if (!isConnected()) {
            initializeConnection();
        }

        Boolean configurable = mailConfig.getConfigurable();

        // Open INBOX folder
        Folder inbox = store.getFolder("INBOX");
        inbox.open(Folder.READ_ONLY);

        // Calculate time threshold
        long timeThreshold = configurable ?
                System.currentTimeMillis() / 1000- scheduledTimeInterval:
                System.currentTimeMillis() / 1000 - mailConfig.getIntervals();
        Date searchDate = new Date(timeThreshold * 1000);

        // Search for messages with attachments after the threshold date
        SearchTerm searchTerm = new ReceivedDateTerm(ComparisonTerm.GE, searchDate);
        jakarta.mail.Message[] messages = inbox.search(searchTerm);

        if (messages.length == 0) {
            inbox.close(false);
            return;
        }

        // Get allowed filenames
        List<String> allowedFilenames = configurable ?
                sourceConfigs.getFirst().getFileNames():
                mailConfig.getFileNames();

        String downloadDir = configurable ?
                sourceConfigs.getFirst().getLocalPath() :
                mailConfig.getDownloadDirectory();

        // Ensure download directory exists
        Files.createDirectories(Paths.get(downloadDir));

        int processedCount = 0;
        for (jakarta.mail.Message message : messages) {
            // Get unique message ID
            String messageId = getMessageId(message);

            // Skip if already processed
            if (processedMessageIds.contains(messageId)) {
                continue;
            }

            boolean downloaded = processMessageAttachments(message, allowedFilenames, downloadDir);

            // Mark as processed only if we successfully processed it
            if (downloaded) {
                processedMessageIds.add(messageId);
                processedCount++;
            }
        }

        System.out.println("Processed " + processedCount + " new messages");
        inbox.close(false);
    }

    /**
     * Get unique identifier for a message
     */
    private String getMessageId(jakarta.mail.Message message) {
        try {

            // Try to get Message-ID header first (most reliable)
            String[] messageIds = message.getHeader("Message-ID");
            if (messageIds != null && messageIds.length > 0) {
                return messageIds[0];
            }

            // Fallback: use combination of date + subject + from
            Date sentDate = message.getSentDate();
            String subject = message.getSubject();
            String from = message.getFrom()[0].toString();
            return sentDate.getTime() + "_" + subject + "_" + from;
        } catch (Exception e) {
            // Last resort: use current time (not ideal but prevents crash)
            return String.valueOf(System.currentTimeMillis());
        }
    }

    /**
     * Process attachments in a message
     * @return true if any attachments were downloaded
     */
    private boolean processMessageAttachments(jakarta.mail.Message message, List<String> allowedFilenames,
                                              String downloadDir) {
        boolean downloaded = false;
        try {
            if (message.getContent() instanceof Multipart) {
                Multipart multipart = (Multipart) message.getContent();

                for (int i = 0; i < multipart.getCount(); i++) {
                    BodyPart bodyPart = multipart.getBodyPart(i);

                    if (Part.ATTACHMENT.equalsIgnoreCase(bodyPart.getDisposition()) ||
                            isAttachment(bodyPart)) {

                        String filename = bodyPart.getFileName();

                        if (filename != null && !filename.isEmpty() && allowedFilenames.contains(filename)) {
                            Path path = Paths.get(downloadDir, filename);

                            // Sanitize path to prevent directory traversal
                            if (!path.normalize().startsWith(Paths.get(downloadDir).normalize())) {
                                System.err.println("Security: Rejected unsafe path for " + filename);
                                continue;
                            }

                            // Skip if file already exists
                            if (Files.exists(path)) {
                                System.out.println("Skipped (already exists): " + filename);
                                continue;
                            }

                            // Save attachment
                            try (InputStream inputStream = bodyPart.getInputStream();
                                 FileOutputStream outputStream = new FileOutputStream(path.toFile())) {

                                byte[] buffer = new byte[4096];
                                int bytesRead;
                                while ((bytesRead = inputStream.read(buffer)) != -1) {
                                    outputStream.write(buffer, 0, bytesRead);
                                }

                                System.out.println("Downloaded: " + filename);
                                downloaded = true;
                            }
                        }
                    }
                }
            }
        } catch (Exception e) {
            System.err.println("Error processing message attachments: " + e.getMessage());
        }
        return downloaded;
    }

    /**
     * Check if body part is an attachment
     */
    private boolean isAttachment(BodyPart bodyPart) throws MessagingException {
        return bodyPart.getFileName() != null;
    }

    /**
     * Generate unique filename with counter to handle duplicates
     */
//    private String generateUniqueFilename(String filename, Map<String, Integer> filenameCounter) {
//        int count = filenameCounter.getOrDefault(filename, 0);
//        filenameCounter.put(filename, count + 1);
//
//        if (count == 0) {
//            return filename;
//        }
//
//        int dotIndex = filename.lastIndexOf('.');
//        if (dotIndex > 0) {
//            String name = filename.substring(0, dotIndex);
//            String extension = filename.substring(dotIndex);
//            return name + "_" + count + extension;
//        } else {
//            return filename + "_" + count;
//        }
//    }

    /**
     * Get configurations from repository
     */
//    private MailConfigEntity getConfigurationsSet() {
//        return mailConfigRepository.findAll().getFirst();
//    }

    /**
     * Test connection
     */
    public boolean testConnection() {
        try {
            initializeConnection();
            boolean connected = isConnected();
            closeConnection();
            return connected;
        } catch (Exception e) {
            System.err.println("Connection test failed: " + e.getMessage());
            return false;
        }
    }
}

