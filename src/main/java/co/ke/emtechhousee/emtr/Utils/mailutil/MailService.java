package co.ke.emtechhousee.emtr.Utils.mailutil;

import co.ke.emtechhousee.emtr.Utils.mailutil.records.AttachmentInfo;
import com.google.api.services.gmail.model.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class MailService {
    private final MailConfig mailConfig;

    @Value("${mail.download-directory}")
    private String downloadDirectory;

    private static final String USER_ID = "me";

    public List<AttachmentInfo> downloadAttachments(String query) throws IOException {
        List<AttachmentInfo> downloadedFiles = new ArrayList<>();

        Path downloadPath = Paths.get(downloadDirectory);
        if (!Files.exists(downloadPath)) {
            Files.createDirectories(downloadPath);
        }

        ListMessagesResponse response =null;
//                mailConfig.users().messages()
//                .list(USER_ID)
//                .setQ(query)
//                .setMaxResults(100L) // Adjust as needed
//                .execute();

        List<Message> messages = response.getMessages();

        if (messages == null || messages.isEmpty()) {
            log.info("No messages found for query: {}", query);
            return downloadedFiles;
        }

        log.info("Found {} messages matching query", messages.size());

        // Process each message
        for (Message message : messages) {
            Message fullMessage =null;
//                    mailConfig.users().messages()
//                    .get(USER_ID, message.getId())
//                    .execute();

            String subject = getHeader(fullMessage, "Subject");
            String from = getHeader(fullMessage, "From");
            String date = getHeader(fullMessage, "Date");

            log.info("Processing email from: {} | Subject: {}", from, subject);

            // Download attachments
            List<AttachmentInfo> files = processMessageParts(
                    fullMessage.getId(),
                    fullMessage.getPayload(),
                    subject,
                    from,
                    date
            );
            downloadedFiles.addAll(files);
        }

        log.info("Downloaded {} attachments total", downloadedFiles.size());
        return downloadedFiles;
    }

    private List<AttachmentInfo> processMessageParts(
            String messageId,
            MessagePart part,
            String subject,
            String from,
            String date
    ) throws IOException {
        List<AttachmentInfo> downloadedFiles = new ArrayList<>();

        if (part.getParts() != null) {
            for (MessagePart subPart : part.getParts()) {
                downloadedFiles.addAll(processMessageParts(messageId, subPart, subject, from, date));
            }
        }

        // Check if this part is an attachment
        if (part.getFilename() != null && !part.getFilename().isEmpty()) {
            String filename = part.getFilename();
            String attachmentId = part.getBody().getAttachmentId();

            if (attachmentId != null) {
                MessagePartBody attachmentBody =null;
//                        mailConfig.users().messages().attachments()
//                        .get(USER_ID, messageId, attachmentId)
//                        .execute();

                byte[] data = Base64.getUrlDecoder().decode(attachmentBody.getData());

                // Create unique filename if needed
                String filepath = downloadDirectory + "/" + filename;
                Path path = Paths.get(filepath);

                // Handle duplicate filenames
                int counter = 1;
                while (Files.exists(path)) {
                    String nameWithoutExt = filename.contains(".")
                            ? filename.substring(0, filename.lastIndexOf("."))
                            : filename;
                    String extension = filename.contains(".")
                            ? filename.substring(filename.lastIndexOf("."))
                            : "";
                    filepath = downloadDirectory + "/" + nameWithoutExt + "_" + counter + extension;
                    path = Paths.get(filepath);
                    counter++;
                }

                try (FileOutputStream fos = new FileOutputStream(filepath)) {
                    fos.write(data);
                }

                log.info("Downloaded: {} ({} bytes)", filename, data.length);

                AttachmentInfo info = new AttachmentInfo(
                filename,
                        filepath,
                        data.length,
                        subject,
                        from,
                        date,
                        messageId);


                downloadedFiles.add(info);
            }
        }

        return downloadedFiles;
    }

    /**
     * Get email header value
     */
    private String getHeader(Message message, String headerName) {
        List<MessagePartHeader> headers = message.getPayload().getHeaders();
        for (MessagePartHeader header : headers) {
            if (headerName.equalsIgnoreCase(header.getName())) {
                return header.getValue();
            }
        }
        return "";
    }

    /**
     * Download attachments from unread emails
     */
    public List<AttachmentInfo> downloadUnreadAttachments() throws IOException {
        return downloadAttachments("is:unread has:attachment");
    }

    /**
     * Download attachments from specific sender
     */
    public List<AttachmentInfo> downloadAttachmentsFromSender(String senderEmail) throws IOException {
        return downloadAttachments("from:" + senderEmail + " has:attachment");
    }

    /**
     * Download attachments by subject keyword
     */
    public List<AttachmentInfo> downloadAttachmentsBySubject(String subjectKeyword) throws IOException {
        return downloadAttachments("subject:" + subjectKeyword + " has:attachment");
    }

    /**
     * Download recent attachments (configurable days)
     */
    public List<AttachmentInfo> downloadRecentAttachments(int days) throws IOException {
        return downloadAttachments("newer_than:" + days + "d has:attachment");
    }

}
