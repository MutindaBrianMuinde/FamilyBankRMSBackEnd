package co.ke.emtechhousee.emtr.Utils.mailutil;

import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.DTOs.SourceLocationResponse;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.Service.SourceLocationService;
import co.ke.emtechhousee.emtr.StandardConfigs.SourceLocationConfigs.enums.SourceType;
import co.ke.emtechhousee.emtr.Utils.mailutil.config.MailConfig;
import jakarta.mail.*;
import jakarta.mail.search.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@Service
@Slf4j
public class MailServiceImpl implements MailService {

    private final MailConfig mailConfig;
    private final SourceLocationService sourceLocationService;
    private Session session;
    private Store store;
    private final Set<String> processedMessageIds = ConcurrentHashMap.newKeySet();

    public MailServiceImpl(SourceLocationService sourceLocationService, MailConfig mailConfig) {
        this.mailConfig = mailConfig;
        this.sourceLocationService = sourceLocationService;
    }

    /**
     * Initialize IMAP connection
     */
    public void initializeConnection() throws Exception {
        Boolean configurable = mailConfig.getConfigurable();
        var sourceConfigs = sourceLocationService.getSourceLocationBySourceType(SourceType.EMAIL);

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
                sourceConfigs.getFirst().getPassword() :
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
            log.error("Error closing IMAP connection: {}", e.getMessage());
        }
    }

    /**
     * Build search term based on provided criteria
     */
    private SearchTerm buildSearchTerm(Date searchDate, List<String> fromEmails, List<String> fileNames) {
        SearchTerm dateTerm = new ReceivedDateTerm(ComparisonTerm.GE, searchDate);

        // If no fromEmails provided, return only date filter
        if (fromEmails == null || fromEmails.isEmpty()) {
            return dateTerm;
        }

        // Build OR search for multiple from addresses
        SearchTerm fromTerm = null;
        for (String email : fromEmails) {
            FromStringTerm currentFromTerm = new FromStringTerm(email);
            fromTerm = (fromTerm == null) ? currentFromTerm : new OrTerm(fromTerm, currentFromTerm);
        }

        // Combine date and from filters with AND
        return new AndTerm(dateTerm, fromTerm);
    }

    /**
     * Main method to read inbox and download attachments
     */
    public void readInboxAndDownloadAttachments(long scheduledTimeInterval,
                                                List<String> fromEmails, List<String> fileNames, String downloadDirectory) throws Exception {
        if (!isConnected()) {
            initializeConnection();
        }

        Boolean configurable = mailConfig.getConfigurable();

        // Open INBOX folder
        Folder inbox = store.getFolder("INBOX");
        inbox.open(Folder.READ_ONLY);

        try {
            // Calculate time threshold
            long timeThreshold = configurable ?
                    System.currentTimeMillis() / 1000 - scheduledTimeInterval :
                    System.currentTimeMillis() / 1000 - mailConfig.getIntervals();
            Date searchDate = new Date(timeThreshold * 1000);

            // Build search term with date and optional from filters
            SearchTerm searchTerm = buildSearchTerm(searchDate, fromEmails, fileNames);

            log.info("Searching emails from date: {} with {} from addresses",
                    searchDate, fromEmails != null ? fromEmails.size() : 0);

            // Execute search
            Message[] messages = inbox.search(searchTerm);

            if (messages.length == 0) {
                log.info("No messages found matching search criteria");
                return;
            }

            log.info("Found {} messages to process", messages.length);

            // Get allowed filenames and download directory
            List<String> allowedFilenames = configurable ?
                    fileNames :
                    mailConfig.getFileNames();

            String downloadDir = configurable ?
                    downloadDirectory :
                    mailConfig.getDownloadDirectory();

            Files.createDirectories(Paths.get(downloadDir));

            // Process messages
            int processedCount = 0;
            for (Message message : messages) {
                String messageId = getMessageId(message);

                if (processedMessageIds.contains(messageId)) {
                    log.debug("Skipping already processed message: {}", messageId);
                    continue;
                }

                boolean downloaded = processMessageAttachments(message, allowedFilenames, downloadDir);

                if (downloaded) {
                    processedMessageIds.add(messageId);
                    processedCount++;
                }
            }

            log.info("Processed {} new messages with attachments", processedCount);

        } finally {
            inbox.close(false);
        }
    }

    @Override
    public SourceLocationResponse findConfigurationsByEmail(String email) {

        return  sourceLocationService.getSourceLocationByUsernameAndSourcweType(email,SourceType.EMAIL);
    }

    /**
     * Overloaded method without fromEmails filter (backward compatibility)
     */

    public void readInboxAndDownloadAttachments(long scheduledTimeInterval) throws Exception {
        readInboxAndDownloadAttachments(scheduledTimeInterval, null, null,null);
    }

    /**
     * Get unique identifier for a message
     */
    private String getMessageId(Message message) {
        try {
            String[] messageIds = message.getHeader("Message-ID");
            if (messageIds != null && messageIds.length > 0) {
                return messageIds[0];
            }

            // Fallback to composite key
            Date sentDate = message.getSentDate();
            String subject = message.getSubject();
            String from = message.getFrom()[0].toString();
            return sentDate.getTime() + "_" + subject + "_" + from;
        } catch (Exception e) {
            log.warn("Error getting message ID, using timestamp: {}", e.getMessage());
            return String.valueOf(System.currentTimeMillis());
        }
    }

    /**
     * Process attachments in a message with filename filtering
     *
     * @return true if any attachments were downloaded
     */
    private boolean processMessageAttachments(Message message,
                                              List<String> allowedFilenames,
                                              String downloadDir) {
        boolean downloaded = false;
        Map<String, Integer> filenameCounter = new HashMap<>();

        try {
            if (!(message.getContent() instanceof Multipart)) {
                return false;
            }

            Multipart multipart = (Multipart) message.getContent();

            for (int i = 0; i < multipart.getCount(); i++) {
                BodyPart bodyPart = multipart.getBodyPart(i);

                if (!isAttachmentPart(bodyPart)) {
                    continue;
                }

                String filename = bodyPart.getFileName();
                if (filename == null || filename.isEmpty()) {
                    continue;
                }

                // Filter by allowed filenames if provided (uses partial matching)
                if (!isFilenameAllowed(filename, allowedFilenames)) {
                    log.debug("Skipping attachment (not in allowed list): {}", filename);
                    continue;
                }

                // Download the attachment
                boolean success = downloadAttachment(bodyPart, filename, downloadDir, filenameCounter);
                if (success) {
                    downloaded = true;
                }
            }

        } catch (Exception e) {
            log.error("Error processing message attachments: {}", e.getMessage(), e);
        }

        return downloaded;
    }

    /**
     * Check if body part is an attachment
     */
    private boolean isAttachmentPart(BodyPart bodyPart) throws MessagingException {
        String disposition = bodyPart.getDisposition();
        return Part.ATTACHMENT.equalsIgnoreCase(disposition) || bodyPart.getFileName() != null;
    }

    /**
     * Check if filename matches any allowed pattern (case-insensitive, partial match)
     *
     * @param filename         The attachment filename to check
     * @param allowedFilenames List of allowed filename patterns
     * @return true if filename is allowed, false otherwise
     */
    private boolean isFilenameAllowed(String filename, List<String> allowedFilenames) {
        // No filter = allow all attachments
        if (allowedFilenames == null || allowedFilenames.isEmpty()) {
            return true;
        }

        String lowerFilename = filename.toLowerCase().trim();

        // Check if filename contains any of the allowed patterns
        for (String allowed : allowedFilenames) {
            String lowerAllowed = allowed.toLowerCase().trim();

            if (lowerFilename.contains(lowerAllowed)) {
                log.debug("Filename '{}' matches pattern '{}'", filename, allowed);
                return true;
            }
        }

        return false;
    }

    /**
     * Download a single attachment
     */
    private boolean downloadAttachment(BodyPart bodyPart, String filename,
                                       String downloadDir, Map<String, Integer> filenameCounter) {
        try {
            // Generate unique filename if needed
            Path basePath = Paths.get(downloadDir, filename);
            Path actualPath = basePath;

            // If file exists, generate unique name
            if (Files.exists(basePath)) {
                String uniqueFilename = generateUniqueFilename(filename, filenameCounter);
                actualPath = Paths.get(downloadDir, uniqueFilename);
                log.info("File exists, using unique name: {}", uniqueFilename);
            }

            // Sanitize path to prevent directory traversal
            if (!actualPath.normalize().startsWith(Paths.get(downloadDir).normalize())) {
                log.error("Security: Rejected unsafe path for {}", filename);
                return false;
            }

            // Save attachment
            try (InputStream inputStream = bodyPart.getInputStream();
                 FileOutputStream outputStream = new FileOutputStream(actualPath.toFile())) {

                byte[] buffer = new byte[8192]; // Larger buffer for better performance
                int bytesRead;
                long totalBytes = 0;

                while ((bytesRead = inputStream.read(buffer)) != -1) {
                    outputStream.write(buffer, 0, bytesRead);
                    totalBytes += bytesRead;
                }

                log.info("Downloaded: {} ({} bytes)", actualPath.getFileName(), totalBytes);
                return true;
            }

        } catch (Exception e) {
            log.error("Error downloading attachment {}: {}", filename, e.getMessage(), e);
            return false;
        }
    }

    /**
     * Generate unique filename by appending counter
     */
    private String generateUniqueFilename(String originalFilename, Map<String, Integer> counter) {
        int count = counter.getOrDefault(originalFilename, 0) + 1;
        counter.put(originalFilename, count);

        int dotIndex = originalFilename.lastIndexOf('.');
        String nameWithoutExt = dotIndex > 0 ? originalFilename.substring(0, dotIndex) : originalFilename;
        String extension = dotIndex > 0 ? originalFilename.substring(dotIndex) : "";

        return nameWithoutExt + "_" + count + extension;
    }
}