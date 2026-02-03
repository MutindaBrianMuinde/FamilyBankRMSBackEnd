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
import java.text.SimpleDateFormat;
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

    public void initializeConnection(String email, String imapPassword,String  hostname, String port) throws Exception {
        Boolean configurable = mailConfig.getConfigurable();

        Properties props = new Properties();
        props.put("mail.store.protocol", "imaps");
        props.put("mail.imaps.host", configurable?hostname: mailConfig.getImapHost());
        props.put("mail.imaps.port", configurable?port:mailConfig.getImapPort());
        props.put("mail.imaps.ssl.enable", "true");
        props.put("mail.imaps.ssl.trust", "*");
        props.put("mail.imaps.timeout", "10000");
        props.put("mail.imaps.connectiontimeout", "10000");

        session = Session.getInstance(props);
        store = session.getStore("imaps");

        String username = configurable ? email : mailConfig.getImapUsername();
        String password = configurable ? imapPassword : mailConfig.getImapPassword();

        store.connect(username, password);
    }

    public boolean isConnected() {
        return store != null && store.isConnected();
    }

    public void closeConnection() {
        try {
            if (store != null && store.isConnected()) {
                store.close();
            }
        } catch (MessagingException e) {
            log.error("Error closing IMAP connection: {}", e.getMessage());
        }
    }

    public void readInboxAndDownloadAttachments(long scheduledTimeInterval,
                                                List<String> fromEmails,
                                                List<String> fileNames,
                                                String downloadDirectory,
                                                String username,
                                                String password,
                                                String hostname,
                                                String port) throws Exception {
        if (!isConnected()) {
            initializeConnection(username, password,hostname,port);
        }

        fromEmails = fromEmails != null ? fromEmails : Collections.emptyList();
        fileNames = fileNames != null ? fileNames : Collections.emptyList();

        Boolean configurable = mailConfig.getConfigurable();

        Folder inbox = store.getFolder("INBOX");
        inbox.open(Folder.READ_ONLY);

        try {
            // Calculate time threshold - FIXED: convert seconds to milliseconds properly
            long timeThresholdSeconds = configurable ?
                    scheduledTimeInterval :
                    mailConfig.getIntervals();

            long currentTimeMillis = System.currentTimeMillis();
            long searchTimeMillis = currentTimeMillis - (timeThresholdSeconds * 1000);
            Date searchDate = new Date(searchTimeMillis);

            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
            log.info("=== SEARCH CONFIGURATION ===");
            log.info("Current time: {}", sdf.format(new Date()));
            log.info("Search from date: {}", sdf.format(searchDate));
            log.info("Time interval: {} seconds ({} hours)", timeThresholdSeconds, timeThresholdSeconds / 3600);
            log.info("From email filter: {}", fromEmails.isEmpty() ? "ALL SENDERS" : fromEmails);
            log.info("Filename filter: {}", fileNames.isEmpty() ? "ALL FILES" : fileNames);
            log.info("===========================");

            SearchTerm searchTerm = buildSearchTerm(searchDate, fromEmails);

            Message[] messages = inbox.search(searchTerm);

            if (messages.length == 0) {
                log.info("No messages found matching search criteria");
                return;
            }

            log.info("Found {} messages matching date/sender criteria", messages.length);

            List<String> allowedFilenames = configurable ? fileNames : mailConfig.getFileNames();
            String downloadDir = configurable ? downloadDirectory : mailConfig.getDownloadDirectory();

            Files.createDirectories(Paths.get(downloadDir));

            int messagesWithAttachments = 0;
            int totalDownloaded = 0;
            int skippedDuplicates = 0;
            int messagesWithoutAttachments = 0;

            for (Message message : messages) {
                String messageId = getMessageId(message);

                // Use add() which returns false if already exists - atomic operation
//                if (!processedMessageIds.add(messageId)) {
//                    skippedDuplicates++;
//                    continue;
//                }

                int downloadedCount = processMessageAttachments(message, allowedFilenames, downloadDir);

                if (downloadedCount > 0) {
                    messagesWithAttachments++;
                    totalDownloaded += downloadedCount;
                } else {
                    messagesWithoutAttachments++;
                    // Remove from processed set if no attachments found
                    processedMessageIds.remove(messageId);
                }
            }

            log.info("=== PROCESSING SUMMARY ===");
            log.info("Messages with attachments: {}", messagesWithAttachments);
            log.info("Total files downloaded: {}", totalDownloaded);
            log.info("Messages without attachments: {}", messagesWithoutAttachments);
            log.info("Duplicate messages skipped: {}", skippedDuplicates);
            log.info("=========================");

        } finally {
            inbox.close(false);
        }
    }

    @Override
    public SourceLocationResponse findConfigurationsByEmail(String email) {
        return sourceLocationService.getSourceLocationByUsernameAndSourcweType(email, SourceType.EMAIL);
    }

    private SearchTerm buildSearchTerm(Date searchDate, List<String> fromEmails) {
        SearchTerm dateTerm = new ReceivedDateTerm(ComparisonTerm.GE, searchDate);

        if (fromEmails == null || fromEmails.isEmpty()) {
            return dateTerm;
        }

        SearchTerm fromTerm = null;
        for (String email : fromEmails) {
            FromStringTerm currentFromTerm = new FromStringTerm(email);
            fromTerm = (fromTerm == null) ? currentFromTerm : new OrTerm(fromTerm, currentFromTerm);
        }

        return new AndTerm(dateTerm, fromTerm);
    }

    private String getMessageId(Message message) {
        try {
            String[] messageIds = message.getHeader("Message-ID");
            if (messageIds != null && messageIds.length > 0) {
                return messageIds[0];
            }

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
     * Process message attachments - returns count of downloaded files
     */
    private int processMessageAttachments(Message message,
                                          List<String> allowedFilenames,
                                          String downloadDir) {
        int downloadedCount = 0;
        Map<String, Integer> filenameCounter = new HashMap<>();

        try {
            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
            String subject = message.getSubject();
            String from = message.getFrom()[0].toString();
            Date receivedDate = message.getReceivedDate();

            Object content = message.getContent();

            if (!(content instanceof Multipart)) {
                log.debug("Message '{}' from {} has no multipart content", subject, from);
                return 0;
            }

            Multipart multipart = (Multipart) content;

            // Recursively process all parts including nested multipart
            List<BodyPart> attachments = findAllAttachments(multipart);

            if (attachments.isEmpty()) {
                log.debug("Message '{}' from {} (received: {}) has no attachments",
                        subject, from, sdf.format(receivedDate));
                return 0;
            }

            log.info("Found {} attachment(s) in message '{}' from {} (received: {})",
                    attachments.size(), subject, from, sdf.format(receivedDate));

            for (BodyPart attachment : attachments) {
                String filename = attachment.getFileName();

                if (filename == null || filename.isEmpty()) {
                    continue;
                }

                if (!isFilenameAllowed(filename, allowedFilenames)) {
                    log.info("  - Skipping '{}' (not in allowed list)", filename);
                    continue;
                }

                boolean success = downloadAttachment(attachment, filename, downloadDir, filenameCounter);
                if (success) {
                    downloadedCount++;
                }
            }

            if (downloadedCount > 0) {
                log.info("Downloaded {}/{} attachments from this message", downloadedCount, attachments.size());
            }

        } catch (Exception e) {
            log.error("Error processing message attachments: {}", e.getMessage(), e);
        }

        return downloadedCount;
    }

    /**
     * Recursively find all attachments in multipart structure
     */
    private List<BodyPart> findAllAttachments(Multipart multipart) throws MessagingException, java.io.IOException {
        List<BodyPart> attachments = new ArrayList<>();

        for (int i = 0; i < multipart.getCount(); i++) {
            BodyPart bodyPart = multipart.getBodyPart(i);

            // Check if this part itself is an attachment
            if (isAttachmentPart(bodyPart)) {
                attachments.add(bodyPart);
            }
            // If it's nested multipart, recurse into it
            else if (bodyPart.getContent() instanceof Multipart) {
                Multipart nestedMultipart = (Multipart) bodyPart.getContent();
                attachments.addAll(findAllAttachments(nestedMultipart));
            }
        }

        return attachments;
    }

//    private boolean isAttachmentPart(BodyPart bodyPart) throws MessagingException {
//        String disposition = bodyPart.getDisposition();
//
//        // Explicitly marked as attachment
//        if (Part.ATTACHMENT.equalsIgnoreCase(disposition)) {
//            return true;
//        }
//
//        // Has filename but not inline (excludes embedded images)
//        if (bodyPart.getFileName() != null && !Part.INLINE.equalsIgnoreCase(disposition)) {
//            return true;
//        }
//
//        return false;
//    }

    private boolean isAttachmentPart(BodyPart part) throws MessagingException {
        return Part.ATTACHMENT.equalsIgnoreCase(part.getDisposition())
                || Part.INLINE.equalsIgnoreCase(part.getDisposition())
                || part.getFileName() != null;
    }


    private boolean isFilenameAllowed(String filename, List<String> allowedFilenames) {
        if (allowedFilenames == null || allowedFilenames.isEmpty()) {
            return true;
        }

        String lowerFilename = filename.toLowerCase().trim();

        for (String allowed : allowedFilenames) {
            String lowerAllowed = allowed.toLowerCase().trim();
            if (lowerFilename.contains(lowerAllowed)) {
                return true;
            }
        }

        return false;
    }

    private boolean downloadAttachment(BodyPart bodyPart, String filename,
                                       String downloadDir, Map<String, Integer> filenameCounter) {
        try {
            Path basePath = Paths.get(downloadDir, filename);
            Path actualPath = basePath;

            if (Files.exists(basePath)) {
                String uniqueFilename = generateUniqueFilename(filename, filenameCounter);
                actualPath = Paths.get(downloadDir, uniqueFilename);
                log.debug("File exists, using unique name: {}", uniqueFilename);
            }

            if (!actualPath.normalize().startsWith(Paths.get(downloadDir).normalize())) {
                log.error("Security: Rejected unsafe path for {}", filename);
                return false;
            }

            try (InputStream inputStream = bodyPart.getInputStream();
                 FileOutputStream outputStream = new FileOutputStream(actualPath.toFile())) {

                byte[] buffer = new byte[8192];
                int bytesRead;
                long totalBytes = 0;

                while ((bytesRead = inputStream.read(buffer)) != -1) {
                    outputStream.write(buffer, 0, bytesRead);
                    totalBytes += bytesRead;
                }

                log.info("  ✓ Downloaded: {} ({} KB)", filename, totalBytes / 1024);
                return true;
            }

        } catch (Exception e) {
            log.error("  ✗ Error downloading attachment {}: {}", filename, e.getMessage());
            return false;
        }
    }

    private String generateUniqueFilename(String originalFilename, Map<String, Integer> counter) {
        int count = counter.getOrDefault(originalFilename, 0) + 1;
        counter.put(originalFilename, count);

        int dotIndex = originalFilename.lastIndexOf('.');
        String nameWithoutExt = dotIndex > 0 ? originalFilename.substring(0, dotIndex) : originalFilename;
        String extension = dotIndex > 0 ? originalFilename.substring(dotIndex) : "";

        return nameWithoutExt + "_" + count + extension;
    }
}